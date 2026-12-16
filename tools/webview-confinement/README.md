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
