# Owner combined Windows delivery staging

The earlier source-generated Windows-only package used application 062040ea and does not contain the new owner fixes. This branch stages exact candidate fbd036a2d27cf5c8688152231fbc3cf75e9802f9, preserving the existing audited generator and Windows-only resource exclusion. No default-branch, release, Android, or existing distribution approval changes.

## Order of remaining gates

1. Require the exact application head's combined backend + packaged Windows acceptance [48755762293](https://github.com/toshio2011/mihon-nooir/actions/runs/48755762293) to pass. Do not dispatch the expensive source-generated staging job before this; the workflow enforces the check.
2. Run [Nooir Hub exact owner combined Windows staging](../../.github/workflows/nooir-owner-combined-delivery.yml) on `audit/nooir-owner-combined-delivery-20261211` using workflow_dispatch when available. This reconstructs from the pinned upstream source, uses the previously validated source-generated compatibility declarations, excludes the Windows-irrelevant GNOME archive, repins the scratch application only, runs the packaged launcher/restart, exact same-backend signed update, atomic progress and concurrent download/reader/conversion acceptance, and stages a portable archive locally on the runner. The artifact contains source/inventory evidence only.
3. Reconcile the new exact backend patch and package inventory with the previously reviewed materials; no old review digest or approval is silently transferred. Additional shaded/native dependency review remains outstanding. Only a substantive review and exact scoped owner approval can authorize binary upload under an updated distribution workflow.
4. Physical Windows testing remains necessary; the local wrapper can compile the pinned source for personal isolated testing with `-ApplicationCommit fbd036a2d27cf5c8688152231fbc3cf75e9802f9`. The wrapper is not yet physically validated. Do not substitute an older app-only or stock-backend ZIP for this combined candidate.

Already passed: exact 85f92cf UI/launcher, c4c09e2 signed download, e30d8d9 actual active backend download overlapping XTC conversion and reading. Do not repeat unrelated work. The candidate fbd036a includes conditional progress and a corrected exact signed-fixture pin, still under test. Automatic read completion, external sync and WebView are not declared complete here.

## Acceptance passed — 12 December 2026

Run 48755762293 completed successfully, including rebuilt server signed v1-to-v2 update, preserved library and restart, atomic progress stale-write refusal, concurrent reading/download/XTC, and Windows managed launcher persistence. Exact source-generated staging may now run. A narrowly scoped workflow-file push trigger initiates this one staging checkpoint; no executable upload is authorized. The same-job package must still pass all required markers and inventory checks.
