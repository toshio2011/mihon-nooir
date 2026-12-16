package nooir.webview.egress;

import java.net.URI;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefRequestContext;

/**
 * Dedicated private-browser candidate. This is not a public endpoint or UI.
 * The owning worker must invoke only after an explicit user-confirmed handoff,
 * against its last successfully committed main-frame URL. No global manager,
 * page JavaScript, cookie file, DevTools listening port or browser arguments.
 */
final class SourceCefCookieSnapshot {
    private static final int MAX_RESULT = 450_000;
    private final CefBrowser browser;
    private final CefRequestContext context;
    private final String host;
    private final BooleanSupplier active;
    private final AtomicBoolean used = new AtomicBoolean();

    SourceCefCookieSnapshot(CefBrowser browser, CefRequestContext context,
            String sourceOrigin, BooleanSupplier active) {
        this.browser = Objects.requireNonNull(browser);
        this.context = Objects.requireNonNull(context);
        URI origin = parse(sourceOrigin);
        if (origin.getRawQuery() != null ||
                !(origin.getRawPath().isEmpty() || "/".equals(origin.getRawPath())))
            throw new IllegalArgumentException("Invalid source origin");
        this.host = origin.getHost();
        this.active = Objects.requireNonNull(active);
        if (!ownsBrowser()) throw new IllegalStateException("Private context required");
    }

    private static URI parse(String url) {
        try {
            if (url == null || url.length() > 2048) throw new IllegalArgumentException();
            URI uri = URI.create(url);
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null ||
                    uri.getRawUserInfo() != null || uri.getRawFragment() != null ||
                    (uri.getPort() != -1 && uri.getPort() != 443))
                throw new IllegalArgumentException();
            return URI.create(uri.toASCIIString());
        } catch (IllegalArgumentException invalid) {
            // Do not preserve a URI parser exception containing a login URL.
            throw new IllegalArgumentException("Invalid source URL");
        }
    }

    private boolean ownsBrowser() {
        return active.getAsBoolean() && !context.isGlobal() && browser.getRequestContext() == context;
    }

    private boolean stillOnPage(String url) {
        return ownsBrowser() && !browser.isLoading() && url.equals(browser.getURL());
    }

    CompletableFuture<String> captureConfirmed(String committedMainFrameUrl) {
        if (!used.compareAndSet(false, true))
            return CompletableFuture.failedFuture(new IllegalStateException("Snapshot already consumed"));
        try {
            URI page = parse(committedMainFrameUrl);
            String url = page.toASCIIString();
            if (!host.equals(page.getHost()) || !stillOnPage(url))
                return CompletableFuture.failedFuture(new IllegalStateException("Snapshot context refused"));
            var client = browser.getDevToolsClient();
            if (client == null)
                return CompletableFuture.failedFuture(new IllegalStateException("Private browser unavailable"));
            // Only one exact page URL is queried; no Storage.getCookies, all-
            // profile enumeration or global cookie visitor. URI syntax excludes
            // quotes and backslashes; keep the guard explicit for the JSON string.
            if (url.indexOf('"') >= 0 || url.indexOf('\\') >= 0)
                return CompletableFuture.failedFuture(new IllegalStateException("Snapshot URL refused"));
            return client.executeDevToolsMethod("Network.getCookies", "{\"urls\":[\"" + url + "\"]}")
                .orTimeout(5, TimeUnit.SECONDS)
                .handle((json, error) -> {
                    if (error != null || json == null || json.isEmpty() ||
                            json.length() > MAX_RESULT || !stillOnPage(url))
                        // Do not propagate native exception details containing credentials.
                        throw new IllegalStateException("Private cookie snapshot unavailable");
                    return json;
                });
        } catch (RuntimeException error) {
            return CompletableFuture.failedFuture(new IllegalStateException("Private cookie snapshot unavailable"));
        }
    }
}
