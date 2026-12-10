"""Windows CI-only, self-signed APK and loopback HTTPS repository.
Never downloads or executes a third-party extension. The server JAR is the
existing exact official pin; all fixture code and certificate keys are generated
in disposable runner storage. Nothing is uploaded as an executable artifact.
"""
import functools
import hashlib
import http.server
import json
import os
import re
from pathlib import Path
import shutil
import ssl
import struct
import subprocess
import tempfile
import threading
import urllib.request
import zipfile
import zlib

VERSION = "v2.4.2366"
SERVER_SHA = "af9feb20af9d7ebe9e30769e6c6ebc7fc7ab1c447388d42e0280b1da5fe07bfd"
PKG = "dev.nooir.qa.extension"
APK = "nooir-signed-v1.6.1.apk"
UPDATE_APK = "nooir-signed-v1.6.2.apk"
PASSWORD = "fixture-only-password"

JAVA = """
package dev.nooir.qa.extension;
import eu.kanade.tachiyomi.source.online.HttpSource;
import eu.kanade.tachiyomi.source.model.*;
import rx.Observable;
import java.util.*;

public final class FixtureSource extends HttpSource {
    public String getName() { return "Nooir Signed Fixture"; }
    public String getLang() { return "en"; }
    public String getBaseUrl() { return "https://127.0.0.1"; }
    public boolean getSupportsLatest() { return true; }
    public long getId() { return 9130000000000416L; }
    public FilterList getFilterList() { return new FilterList(Collections.emptyList()); }

    private SManga manga(boolean destination) {
        SManga m = SManga.Companion.create();
        m.setUrl(destination ? "/manga/migration" : "/manga/fixture");
        m.setTitle(destination ? "Nooir Migration Destination" : "Nooir Signed Fixture Manga");
        m.setAuthor("Nooir QA");
        m.setDescription("Original synthetic test data");
        m.setThumbnail_url(getBaseUrl() + "/page0.png");
        m.setGenre("Test");
        m.setStatus(1);
        return m;
    }
    private MangasPage listing() { return new MangasPage(Collections.singletonList(manga(false)), false); }
    public Observable<MangasPage> fetchPopularManga(int page) { return Observable.just(listing()); }
    public Observable<MangasPage> fetchLatestUpdates(int page) { return Observable.just(listing()); }
    public Observable<MangasPage> fetchSearchManga(int page, String query, FilterList filters) {
        return Observable.just(query.equals("Migration") ? new MangasPage(Collections.singletonList(manga(true)), false) : listing());
    }
    public Observable<SManga> fetchMangaDetails(SManga m) {
        return Observable.just(manga("/manga/migration".equals(m.getUrl())));
    }
    public Observable<List<SChapter>> fetchChapterList(SManga m) {
        SChapter ch = SChapter.Companion.create();
        ch.setUrl("/manga/migration".equals(m.getUrl()) ? "/migration/chapter/1" : "/chapter/1");
        ch.setName("Chapter 1");
        ch.setChapter_number(1f);
        ch.setDate_upload(1700000000000L);
        return Observable.just(Collections.singletonList(ch));
    }
    public Observable<List<Page>> fetchPageList(SChapter ch) {
        return Observable.just(Arrays.asList(
            new Page(0, "", getBaseUrl() + "/page0.png", null),
            new Page(1, "", getBaseUrl() + "/page1.png", null)
        ));
    }
}
"""
MANIFEST = """<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="dev.nooir.qa.extension" android:versionCode="1" android:versionName="1.6.1">
    <uses-sdk android:minSdkVersion="23" android:targetSdkVersion="28"/>
    <uses-feature android:name="tachiyomi.extension"/>
    <application android:label="@string/app_name" android:icon="@drawable/fixture_icon" android:hasCode="true">
        <meta-data android:name="tachiyomi.extension.class" android:value=".FixtureSource"/>
        <meta-data android:name="tachiyomix.name" android:value="Nooir Signed Fixture"/>
        <meta-data android:name="tachiyomix.extensionLib" android:value="1.6"/>
        <meta-data android:name="tachiyomi.extension.nsfw" android:value="0"/>
    </application>
</manifest>"""


def run(*args, **kwargs):
    subprocess.run([str(x) for x in args], check=True, **kwargs)


def png(rgb):
    def chunk(tag, payload):
        return struct.pack(">I", len(payload)) + tag + payload + struct.pack(">I", zlib.crc32(tag + payload) & 0xffffffff)
    raw = (b"\0" + bytes(rgb) * 64) * 96
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 64, 96, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b""))


def main():
    assert os.environ.get("GITHUB_ACTIONS") == "true" and os.name == "nt", "Windows CI only"
    java_home = Path(os.environ["JAVA_HOME"])
    java = java_home / "bin/java.exe"
    keytool = java_home / "bin/keytool.exe"
    sdk = Path(os.environ.get("ANDROID_HOME") or os.environ["ANDROID_SDK_ROOT"])
    tools = sorted((p for p in (sdk / "build-tools").iterdir()
                    if (p / "lib/d8.jar").is_file() and (p / "lib/apksigner.jar").is_file()
                    and (p / "aapt2.exe").is_file()), key=lambda p: (p.name in ("35.0.0", "36.0.0"), p.name), reverse=True)[0]
    android = sorted((p for p in (sdk / "platforms").glob("android-*/android.jar")
                      if p.is_file()), key=lambda p: (p.parent.name in ("android-35", "android-36"), p.parent.name), reverse=True)[0]
    print("Fixture SDK:", tools.name, android.parent.name, flush=True)
    openssl = shutil.which("openssl") or r"C:\Program Files\Git\usr\bin\openssl.exe"
    with tempfile.TemporaryDirectory(prefix="nooir-extension-ci-") as temp:
        root = Path(temp)
        repo = root / "repo"
        (repo / "apk").mkdir(parents=True)
        (repo / "icon").mkdir()
        server = root / ("Suwayomi-Server-" + VERSION + ".jar")
        url = ("https://github.com/Suwayomi/Suwayomi-Server/releases/download/"
               + VERSION + "/" + server.name)
        with urllib.request.urlopen(url, timeout=60) as src, server.open("wb") as dst:
            remaining = 400_000_000
            while block := src.read(1024 * 1024):
                remaining -= len(block)
                assert remaining >= 0, "Server exceeds verified cache size limit"
                dst.write(block)
        with server.open("rb") as f:
            assert hashlib.file_digest(f, "sha256").hexdigest() == SERVER_SHA, "Pinned JAR checksum mismatch"
        with zipfile.ZipFile(server) as z:
            assert "eu/kanade/tachiyomi/source/online/HttpSource.class" in z.namelist()
        print("PASS: official pinned server SHA-256 verified", flush=True)

        source = root / "FixtureSource.java"
        source.write_text(JAVA, encoding="utf-8")
        classes = root / "classes"
        classes.mkdir()
        run(java_home / "bin/javac.exe", "--release", "8", "-cp", str(server) + os.pathsep + str(android),
            "-d", classes, source)
        fixture_jar = root / "fixture-classes.jar"
        run(java_home / "bin/jar.exe", "cf", fixture_jar, "-C", classes, ".")
        dex = root / "dex"
        dex.mkdir()
        run(java, "-cp", tools / "lib/d8.jar", "com.android.tools.r8.D8", "--min-api", "23", "--lib", android,
            "--classpath", server, "--output", dex, fixture_jar)
        manifest = root / "AndroidManifest.xml"
        manifest.write_text(MANIFEST, encoding="utf-8")
        unsigned = root / "unsigned.apk"
        # Use normal compiled resources, as real extension APKs do. The previous
        # manifest-only fixture hit the pinned parser on an empty resource table.
        values = root / "res" / "values"
        drawable = root / "res" / "drawable"
        values.mkdir(parents=True)
        drawable.mkdir(parents=True)
        (values / "strings.xml").write_text('<resources><string name="app_name">Tachiyomi: Nooir Signed Fixture</string></resources>', encoding="utf-8")
        (drawable / "fixture_icon.png").write_bytes(png((255, 0, 0)))
        compiled = root / "compiled-res.zip"
        run(tools / "aapt2.exe", "compile", "--dir", root / "res", "-o", compiled)
        run(tools / "aapt2.exe", "link", "-o", unsigned, "--manifest", manifest, "-I", android, compiled)
        with zipfile.ZipFile(unsigned, "a", compression=zipfile.ZIP_DEFLATED) as z:
            z.write(dex / "classes.dex", "classes.dex")
        keystore = root / "fixture-signing.p12"
        run(keytool, "-genkeypair", "-alias", "fixture", "-keyalg", "RSA", "-keysize", "2048",
            "-validity", "2", "-dname", "CN=Nooir disposable CI fixture",
            "-storetype", "PKCS12", "-keystore", keystore, "-storepass", PASSWORD, "-keypass", PASSWORD)
        der = root / "signer.der"
        run(keytool, "-exportcert", "-alias", "fixture", "-keystore", keystore,
            "-storepass", PASSWORD, "-file", der)
        signer = hashlib.sha256(der.read_bytes()).hexdigest()
        signed = repo / "apk" / APK
        run(java, "-jar", tools / "lib/apksigner.jar", "sign", "--ks", keystore, "--ks-key-alias", "fixture",
            "--ks-pass", "pass:" + PASSWORD, "--key-pass", "pass:" + PASSWORD,
            "--v1-signing-enabled", "true", "--v2-signing-enabled", "true", "--out", signed, unsigned)
        def verified_signer(apk):
            result = subprocess.run([str(java), "-jar", str(tools / "lib/apksigner.jar"),
                                     "verify", "--verbose", "--print-certs", str(apk)],
                                    capture_output=True, text=True)
            if result.returncode != 0:
                return None
            digests = [line.split(":", 1)[1].strip().lower() for line in result.stdout.splitlines()
                       if line.startswith("Signer #") and "certificate SHA-256 digest:" in line]
            return digests[0] if len(digests) == 1 else None
        assert verified_signer(signed) == signer, "APK certificate differs from reviewed fixture certificate"
        assert verified_signer(unsigned) is None, "Unsigned fixture incorrectly verified"
        tampered = root / "tampered.apk"
        with zipfile.ZipFile(signed) as src, zipfile.ZipFile(tampered, "w") as dst:
            for info in src.infolist():
                payload = src.read(info.filename)
                if info.filename == "classes.dex":
                    payload = payload[:-1] + bytes([payload[-1] ^ 1])
                dst.writestr(info, payload)
        assert verified_signer(tampered) is None, "Modified signed fixture incorrectly verified"
        wrong_key = root / "wrong-signing.p12"
        run(keytool, "-genkeypair", "-alias", "fixture", "-keyalg", "RSA", "-keysize", "2048",
            "-validity", "2", "-dname", "CN=Nooir alternative disposable fixture",
            "-storetype", "PKCS12", "-keystore", wrong_key, "-storepass", PASSWORD, "-keypass", PASSWORD)
        wrong_apk = root / "wrong-signer.apk"
        run(java, "-jar", tools / "lib/apksigner.jar", "sign", "--ks", wrong_key, "--ks-key-alias", "fixture",
            "--ks-pass", "pass:" + PASSWORD, "--key-pass", "pass:" + PASSWORD,
            "--v1-signing-enabled", "true", "--v2-signing-enabled", "true", "--out", wrong_apk, unsigned)
        wrong_signer = verified_signer(wrong_apk)
        assert wrong_signer is not None and wrong_signer != signer
        print("PASS: independent apksigner oracle: trusted signed, unsigned, tampered and wrong signer distinguished", flush=True)
        print("PASS: locally built fixture APK signature verified", flush=True)

        # Build a real newer manifest with the same package, source and signer.
        # Use its separate URL rather than advertising new metadata for v1 bytes.
        manifest2 = root / "AndroidManifest-v2.xml"
        manifest2.write_text(MANIFEST.replace('android:versionCode="1"', 'android:versionCode="2"')
                             .replace('android:versionName="1.6.1"', 'android:versionName="1.6.2"'), encoding="utf-8")
        unsigned2 = root / "unsigned-v2.apk"
        run(tools / "aapt2.exe", "link", "-o", unsigned2, "--manifest", manifest2, "-I", android, compiled)
        with zipfile.ZipFile(unsigned2, "a", compression=zipfile.ZIP_DEFLATED) as z:
            z.write(dex / "classes.dex", "classes.dex")
        signed2 = repo / "apk" / UPDATE_APK
        run(java, "-jar", tools / "lib/apksigner.jar", "sign", "--ks", keystore, "--ks-key-alias", "fixture",
            "--ks-pass", "pass:" + PASSWORD, "--key-pass", "pass:" + PASSWORD,
            "--v1-signing-enabled", "true", "--v2-signing-enabled", "true", "--out", signed2, unsigned2)
        expected_sha = hashlib.sha256(signed2.read_bytes()).hexdigest()

        def verify_reviewed_update(apk, digest, expected_signer, package, version_code, version_name):
            # CI-only reference gate. Verify all facts on one private snapshot.
            # Production must enforce equivalent checks inside the installer,
            # using the same bytes for validation and conversion/class loading.
            with tempfile.TemporaryDirectory(prefix="reviewed-apk-", dir=root) as temp:
                snapshot = Path(temp) / "candidate.apk"
                with apk.open("rb") as src:
                    data = src.read(16_000_001)
                if not 0 < len(data) <= 16_000_000 or hashlib.sha256(data).hexdigest() != digest:
                    return False
                snapshot.write_bytes(data)
                if verified_signer(snapshot) != expected_signer:
                    return False
                result = subprocess.run([str(tools / "aapt2.exe"), "dump", "badging", str(snapshot)],
                                        capture_output=True, text=True)
                if result.returncode != 0:
                    return False
                header = next((line for line in result.stdout.splitlines() if line.startswith("package: ")), "")
                fields = dict(re.findall(r"([A-Za-z]+)='([^']*)'", header))
                return (fields.get("name") == package and fields.get("versionCode") == str(version_code)
                        and fields.get("versionName") == version_name)

        assert verify_reviewed_update(signed2, expected_sha, signer, PKG, 2, "1.6.2")
        assert not verify_reviewed_update(signed2, "0" * 64, signer, PKG, 2, "1.6.2")
        assert not verify_reviewed_update(signed2, expected_sha, signer, PKG + ".other", 2, "1.6.2")
        assert not verify_reviewed_update(signed2, expected_sha, signer, PKG, 3, "1.6.2")
        assert not verify_reviewed_update(signed2, expected_sha, signer, PKG, 2, "1.6.3")
        for rejected in (unsigned2, wrong_apk, tampered):
            assert not verify_reviewed_update(rejected, hashlib.sha256(rejected.read_bytes()).hexdigest(),
                                              signer, PKG, 2, "1.6.2")
        assert not verify_reviewed_update(signed, hashlib.sha256(signed.read_bytes()).hexdigest(),
                                          signer, PKG, 2, "1.6.2")
        print("PASS: CI-only exact update snapshot binds SHA-256, verified signer, package and version; negative candidates rejected", flush=True)
        # Exercise the JVM verifier candidate with the real APK parser and
        # Android signature verification library, independently of the CLI oracle.
        # This does not enable the pinned server's update mutation.
        wrong2 = root / "wrong-signer-v2.apk"
        v2only = root / "v2-only.apk"
        # A v2-only APK must declare minSdk >= 24; otherwise apksig correctly
        # requires v1 signing for supported API 23 devices.
        manifest_v2only = root / "AndroidManifest-v2-only.xml"
        manifest_v2only.write_text(manifest2.read_text(encoding="utf-8")
                                   .replace('android:minSdkVersion="23"', 'android:minSdkVersion="24"'),
                                   encoding="utf-8")
        unsigned_v2only = root / "unsigned-v2-only.apk"
        run(tools / "aapt2.exe", "link", "-o", unsigned_v2only, "--manifest", manifest_v2only, "-I", android, compiled)
        with zipfile.ZipFile(unsigned_v2only, "a", compression=zipfile.ZIP_DEFLATED) as z:
            z.write(dex / "classes.dex", "classes.dex")
        for output, key, v1, unsigned_input in ((wrong2, wrong_key, "true", unsigned2),
                                                (v2only, keystore, "false", unsigned_v2only)):
            run(java, "-jar", tools / "lib/apksigner.jar", "sign", "--ks", key, "--ks-key-alias", "fixture",
                "--ks-pass", "pass:" + PASSWORD, "--key-pass", "pass:" + PASSWORD,
                "--v1-signing-enabled", v1, "--v2-signing-enabled", "true", "--out", output, unsigned_input)
        tampered2 = root / "tampered-v2.apk"
        with zipfile.ZipFile(signed2) as src, zipfile.ZipFile(tampered2, "w") as dst:
            for info in src.infolist():
                payload = src.read(info.filename)
                if info.filename == "classes.dex":
                    payload = payload[:-1] + bytes([payload[-1] ^ 1])
                dst.writestr(info, payload)
        assert verified_signer(wrong2) == wrong_signer
        assert verified_signer(v2only) == signer
        assert verified_signer(tampered2) is None
        verifier_sources = Path(__file__).resolve().parents[2] / "backend-repair" / "extension-security"
        verifier_classes = root / "verifier-classes"
        verifier_classes.mkdir()
        verifier_cp = os.pathsep.join(map(str, (tools / "lib/apksigner.jar", server)))
        run(java_home / "bin/javac.exe", "--release", "21", "-cp", verifier_cp,
            "-d", verifier_classes, verifier_sources / "ReviewedApkUpdate.java",
            verifier_sources / "ReviewedApkUpdateSmoke.java")
        run(java, "-cp", str(verifier_classes) + os.pathsep + verifier_cp,
            "dev.nooir.backend.security.ReviewedApkUpdateSmoke",
            root / "private-verifier", PKG, signer, signed2, signed, unsigned2, wrong2, tampered2, v2only)

        # Negative fixtures never reach the server installer. This is an oracle
        # for future pre-execution enforcement, NOT backend enforcement itself.

        (repo / "repo.json").write_text(json.dumps({"index_v2": None, "meta": {
            "name": "Nooir signed CI fixture", "shortName": "QA", "website": "https://127.0.0.1",
            "signingKeyFingerprint": signer}}), encoding="utf-8")
        (repo / "index.min.json").write_text(json.dumps([{
            "name": "Tachiyomi: Nooir Signed Fixture", "pkg": PKG, "apk": APK,
            "lang": "en", "version": "1.6.1", "code": 1, "nsfw": 0,
            "sources": [{"id": 9130000000000416, "lang": "en", "name": "Nooir Signed Fixture",
                         "baseUrl": "https://127.0.0.1"}]}]), encoding="utf-8")
        (repo / "page0.png").write_bytes(png((255, 0, 0)))
        (repo / "page1.png").write_bytes(png((0, 0, 255)))
        (repo / "icon" / (PKG + ".png")).write_bytes(png((255, 0, 0)))

        cert, key = root / "tls.pem", root / "tls.key"
        run(openssl, "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "2",
            "-subj", "/CN=127.0.0.1", "-addext", "subjectAltName=IP:127.0.0.1",
            "-out", cert, "-keyout", key)
        # Add only the disposable fixture CA to a *copy* of the JDK truststore.
        # No insecure TLS flags, global trust edits or production code changes.
        trust = root / "fixture-cacerts"
        shutil.copyfile(java_home / "lib/security/cacerts", trust)
        run(keytool, "-importcert", "-noprompt", "-alias", "nooir-ci-fixture",
            "-file", cert, "-keystore", trust, "-storepass", "changeit")
        class FixtureHandler(http.server.SimpleHTTPRequestHandler):
            # Index contents deliberately change during the same fixture run.
            # No heuristic caching or same-second If-Modified-Since 304s.
            def end_headers(self):
                self.send_header("Cache-Control", "no-store, max-age=0")
                super().end_headers()

            def send_head(self):
                if "If-Modified-Since" in self.headers:
                    del self.headers["If-Modified-Since"]
                return super().send_head()

        handler = functools.partial(FixtureHandler, directory=str(repo))
        httpd = http.server.ThreadingHTTPServer(("127.0.0.1", 443), handler)
        context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        context.load_cert_chain(cert, key)
        httpd.socket = context.wrap_socket(httpd.socket, server_side=True)
        threading.Thread(target=httpd.serve_forever, daemon=True).start()
        try:
            env = dict(os.environ)
            env["NOOIR_REAL_EXTENSION_FIXTURE_JAR"] = str(server)
            env["NOOIR_FIXTURE_SIGNER"] = signer
            env["NOOIR_FIXTURE_INDEX"] = str(repo / "index.min.json")
            env["JAVA_TOOL_OPTIONS"] = ('-Djavax.net.ssl.trustStore="' + trust.as_posix() +
                                        '" -Djavax.net.ssl.trustStorePassword=changeit')
            run("cmd.exe", "/d", "/c", "gradle", "-p", "desktop/compose-preview", "qaCatalogInstall",
                "--no-daemon", "--stacktrace", env=env)
        finally:
            httpd.shutdown()
            httpd.server_close()


if __name__ == "__main__":
    main()
