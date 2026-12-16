# Dedicated Chromium proxy integration gate

The existing backend loads Chromium in its own shared JVM alongside the
extension network helper. A process-wide proxy cannot safely be installed
there for individual source sessions. This adapter is for a dedicated
browser process only. It disables implicit loopback bypass and QUIC,
does not include credentials in browser arguments, and supplies them only
for the exact active loopback proxy's Basic challenge.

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
