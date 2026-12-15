# Final candidate integration — 15 December 2026

This branch combines core 6284639cf45395006c2b0250ce922aad8ceb95d3 and guarded WebView 8b67121a5eb937189c9b435d32dd046600ed4649 from common ancestor 7a5683e09112ea7d5d0aca7d8eb0843022493cc1. Both sides' changed-path sets were compared through GitHub; no path overlaps. The WebView production sources are identical to the accepted guard branch. The workflow changes only enable combined source, Windows launcher, owner desktop and real guarded browser gates on this branch.

Previously accepted core is preserved, including automatic reading completion, conditional remote pulls, explicit and opt-in automatic publishing, graceful restart, concurrent conversion/download/reader, and exact signed extension runtime. Real guarded browser acceptance 49461799330 and policy test 49461799434 passed prior to integration.

The guarded mode is still fixture-only. Do not enable arbitrary external URLs or claim production WebView compatibility. The next implementation must bind a user-selected source origin and session credentials to the owned backend, establish a fail-closed network egress boundary, and demonstrate actual source-session handoff and UI acceptance. No previous distribution approval transfers to this new candidate. Android overlay/source inputs are unchanged; run the final Android package validation only when the final integrated release inputs are ready.

No executable upload or public release is authorized by this branch. Keep the user's normal library untouched; final owner testing is one complete consolidated Windows package and corresponding Android APK, not intermediate builds.
