# Windows isolated QA delivery — remaining decision

The Windows executable, managed backend, signed extensions and portable ZIP staging have already passed. The latest exact reviewed-source assembly also passed, including 97/97 H2 nested resources. There is no known runtime blocker to the isolated QA build.

**Do not repeat the full build until the distribution review is complete.** The previous workflow always threw at its approval gate; the corrected workflow retains a real installable portable ZIP only after a substantive approval is recorded and the rebuilt package matches reviewed components. This is not authorization to publish a release or use a production library.

## Evidence for the review

- [Exact Windows runtime and ZIP staging](https://github.com/toshio2011/mihon-nooir/actions/runs/48717666153)
- [Exact staged package inventory](https://github.com/toshio2011/mihon-nooir/actions/runs/48717666153/artifacts/16490085713)
- [Modified backend and H2 source, generated compatibility Java source and indexed notices](https://github.com/toshio2011/mihon-nooir/actions/runs/48727036349/artifacts/16491879939): SHA-256 3852657b1310fdb11b703a72b3a3cfca6e4ee4185213082332f40ac45d6aa18e
- [Exact Temurin runtime source and build materials](https://github.com/toshio2011/mihon-nooir/actions/runs/48712359299/artifacts/16485469068): SHA-256 87092b72d7a2b4d3fce753c52e205d3f2af9f98f26b36e62ee01eab0d9a31bcd

Outstanding substantive review: determine the applicable terms and corresponding source/notice obligations of the remaining shaded and native dependencies (including upstream bundled WebUI, JCEF interface, GraalVM, Jakarta/Jetty, Logback and native Skiko/JNA). Embedded metadata is not a complete license determination. The exact inventory contains 114 POM occurrences, of which 81 have no direct license declaration and may inherit parent metadata. Preserve distinct notice blobs and fulfill any additional source requirements before approving. No legal clearance is inferred from a successful build, a license name, or a user's request to keep developing.

Once the reviewer has actually completed that review and the owner explicitly approves distribution of the isolated QA artifact, record the reviewer decision in repository documentation and add `tools/distribution-audit/WINDOWS_DISTRIBUTION_APPROVAL.json` on this audit branch with scope `Nooir Hub Windows x64 isolated QA artifact only`, reviewedEvidenceSha256 `5c20920176757175c1f5d884051a535576145878848831191b24b5ac8b7b6b67`, recipientSourceSha256 and javaSourceSha256 as above, distributionReviewComplete true, and a substantive reviewReference. The approval record must not be created merely to make CI green. It triggers a final rebuild, exact-material comparison, same-JAR launcher/security tests, and actual portable ZIP upload alongside corresponding source. The latest approved materials must remain accessible. If additional source is required, revise the recipient bundle and pin after review. The current record is absent and the executable upload gate remains closed.

The portable package is an unsigned isolated QA artifact, not a production upgrade, installer, official release, or claim that the embedded WebView UI is complete. No Android build or main branch change is involved.
