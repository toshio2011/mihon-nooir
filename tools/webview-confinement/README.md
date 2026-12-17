# Windows OS egress probe

A disposable hosted Windows CI test of Windows Filtering Platform's dynamic
per-executable outbound rules. It matches only a freshly copied test binary
and blocks IPv4 destinations other than the exact gateway address and TCP
port, blocks other protocols and IPv6, and checks that the parent can still
use a denied port. No public destination, persistent firewall change or
distribution artifact. Requires the hosted runner's WFP permissions.

This is not a release sandbox. Path filtering alone does not contain spawned
unfiltered executables, OS DNS broker activity or a process that can modify
the controller. A production worker still needs a restricted identity,
complete child-process confinement, fail-closed lifetime coordination and
actual browser adversarial acceptance before activation.

## Selected production direction

Use a dedicated CEF worker per source-browser session, with the same bounded lifecycle as the pinned Suwayomi server: one active owner, create on connection, destroy when that owner closes. Suwayomi's current WebView is a process-global singleton; it is a protocol and lifecycle reference, not an OS confinement model.

The worker will be controlled by an MSI-installed Windows policy service so the desktop UI stays unelevated. The service must enforce egress for the worker JVM and every verified CEF child executable before the worker resumes, and keep that policy effective through service failures and worker teardown. The current dynamic WFP probe is CI-only and does not meet that lifetime requirement. Production browsing stays disabled until the service, owned IPC, per-session CEF context, source-scoped handoff and Windows adversarial tests pass.

JDK 21 jpackage supports service launchers and replacement WiX service resources. First prove whether that supports the broker cleanly; preserve the approved inventory and image checks while doing so.

This choice changes packaging: the current jpackage --win-per-user-install MSI cannot register a privileged service. The production installer must move to a machine-wide MSI with explicit service install, upgrade, stop and uninstall behavior. Preserve per-user library data; verify clean install, upgrade and uninstall on Windows.

## Persistent-policy precursor test

The path probe now installs a persistent WFP provider, sublayer, and filters for one copied executable. It closes the policy-owning engine, proves the exact loopback TCP exception and other address/port/protocol denials remain, then removes the owned provider and confirms access returns. This validates persistence across owner-handle closure only; it is not integrated into a Windows service, does not prove crash cleanup or child-process confinement, and does not enable production browsing.
