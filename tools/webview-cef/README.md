# Dedicated Chromium proxy integration gate

The existing backend loads Chromium in its own shared JVM alongside the
extension network helper. A process-wide proxy cannot safely be installed
there for individual source sessions. This adapter is for a dedicated
browser process only. It disables implicit loopback bypass and QUIC,
does not include credentials in browser arguments, and supplies them only
for the exact active loopback proxy's Basic challenge. In the Chrome runtime
`--disable-chrome-login-prompt` delegates challenges to the CEF client handler
([CEF #3603](https://github.com/chromiumembedded/cef/issues/3603)). Without it
the pinned Windows probe failed with `ERR_INVALID_AUTH_CREDENTIALS` and zero
callback invocations. The native test checks the switch was applied and requires
a real credential grant in addition to the parent-observed TLS ClientHello.
This does not remove or bypass gateway authentication.

The Windows CI probe uses the verified pinned JCEF runtime and actual
CONNECT gateway, a synthetic HTTPS origin, and a loopback-only injected
TCP sink. It requires Chromium's actual TLS ClientHello after proxy
authentication, with no TLS certificate overrides, and tests rejection
of direct loopback navigation. It does not claim successful HTTPS page
rendering, public browsing, OS network confinement or cookie handoff.

Do not wire this adapter to production browsing until a separately
owned Chromium worker (not the shared backend JVM), independently
enforced egress confinement and an authenticated, source-specific cookie
handoff are implemented and exercised. Do not distribute executable
artifacts based on this transport probe.

The CI integration now launches the dedicated copied JVM suspended, installs dynamic WFP policies for the JVM and verified native helper executables, and passes the ephemeral gateway credential through an explicit inherited stdin pipe. The unfiltered parent owns the gateway and TLS-record sink. A job object owns the worker tree; the test requires a live canary positive control, direct TCP rejection inside the worker, native proxy authentication and an empty job before policy cleanup. This is still not a production sandbox: arbitrary executable spawning, operating-system brokered networking and non-admin deployment remain open.

## Browser-context cookie bridge candidate

The private browser adapter requests only the confirmed main-frame HTTPS URL via the browser's own DevTools client. It refuses a global context, navigation changes, a repeated snapshot and oversized replies. No DevTools TCP listener, page JavaScript, cookie file or global cookie manager is used. The backend consumes the one-use ticket and independently requires exact host, Secure, host-only, eligible path, unpartitioned status and valid expiry, preserving HttpOnly and session semantics. A source instance cannot receive another instance's ticket. The dedicated native probe separately exercises synthetic cookie set/query and cross-host refusal on the pinned native runtime, and the backend regression tests exercise the real scoped jar.

These are still separate probes. There is no approved production worker IPC for the actual cookie payload, real HTTPS login or user confirmation UI. The adapter is not activated. A future integration must bind the owner and source instance to a private worker, prove context isolation and successful HTTPS rendering, consume the ticket on cancellation/failure, and enforce OS confinement before enabling the UI. No executable upload or distribution clearance is implied.
