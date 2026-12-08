# Nooir Hub release playbook — preserve existing users, deliver tested builds

Owner direction reaffirmed 2026-12-08. Nooir Hub is the continuation of MihonNooir. Reuse the established release process; do not turn every update into a new signing or packaging project. This playbook controls delivery priorities; it does not waive repository protections, distribution obligations or release authorization. Historical experiments remain evidence, not new mandatory steps.

## 1. Permanent compatibility contract

- Keep the existing persistent Android signing key/certificate and package ID `dev.nooir.mihontrial.foss`. Never generate a replacement key or change the install identity to unblock CI. Use the existing four signing secret references without printing their values.
- Preserve FOSS variants, updater channel/asset contract, published releases and normal in-place updates. Use the established versioning process for a public successor; do not overwrite v1.0.22. Same-version signed candidates are test-only.
- Preserve existing database/library/download paths, bookmarks, reading progress, legacy .tachibk backups and extension 1.4/1.6 compatibility. Test migrations on disposable representative data. Rebranding is not a new installation.
- On Windows, preserve normal app data, existing backend trust, portable archive/EXE names and updater compatibility. The owner requires **one self-contained Windows x64 portable ZIP: extract and double-click the EXE**. Include the required UI/backend runtimes and reading service; no PowerShell, command line, separate Java install, secondary runtime/package download, or manual environment configuration. Normal content/source network requests are distinct from setup prerequisites. Any isolated test must enforce a separate data root automatically through its executable, not ask the owner to configure it. Internal developer scripts are not user deliverables. Isolated QA is not production migration approval.
- Keep official releases separate from test delivery. Owner approval for candidate signing is already recorded; public publishing requires separate explicit authorization.

## 2. Normal release sequence

1. Identify the previous successful release/tag and exact working workflow. Freeze tested source, scope and intended version.
2. Review only the changed components and relevant regression risks. Reuse successful exact-source evidence; a new commit that only records notes does not invalidate application tests.
3. Reuse the established signing and packaging paths. If an additional control is necessary, record its concrete purpose, cost, owner and completion condition **before** introducing it. Preserve existing access restrictions; never route around a failed protection gate.
4. Build the candidate once through the accepted pipeline, verify the exact package identity/certificate/permissions, and test in-place upgrade plus relevant data migration. For Windows, retain matching source, applicable license/notice materials and final checksums alongside the actual packaged build from the same run.
5. Deliver downloadable test artifacts with version, source SHA, build/run link, checksum, installation instructions, known limitations and data-isolation instructions where applicable. Record artifact expiry and distinguish actual installables from evidence-only archives.
6. Obtain hands-on acceptance, then separately authorize the public release. Use the same identity, update mechanism and versioning procedure. Do not publish a test-only candidate as stable.

## 3. Stop repeating work

- A passed gate stays passed for the exact tested source and relevant unchanged inputs. Rerun only if a relevant input changes or a concrete defect invalidates the result. Explain which gate and why.
- Diagnose the actual failing step before retrying. Do not start repeated identical runs when an environment rejects the job before execution.
- Each work session must either close a named blocker, deliver a real artifact, or identify the specific required owner action. A status check is not implementation progress. Do not invent work to fill a progress report.
- Do not expand scope to upstream feature upgrades, renderer experiments or new QA infrastructure while delivery is blocked. Defer enhancements to the next cycle.
- Keep one current checkpoint containing source, successful run IDs, unresolved gates, next action and responsible party; use existing detailed evidence files rather than duplicating full reports.
- Do not describe a successful build as a downloadable or release-ready package when the artifact was discarded, is debug-only, or still lacks required distribution approval.

## 4. Current checkpoint — 2026-12-08

Public baseline: v1.0.22. Frozen integrated source: PR #192, `ca23f00aeb6323f2837660fd7635f24ec4aaba4d`. Do not modify application source solely to get packaging working.

| Gate | Verified evidence / current state | Next action |
|---|---|---|
| Android general and focused tests | [47783217904](https://github.com/toshio2011/mihon-nooir/actions/runs/47783217904), [47783218064](https://github.com/toshio2011/mihon-nooir/actions/runs/47783218064) passed | Reuse |
| Android no-key preflight | [47905950616](https://github.com/toshio2011/mihon-nooir/actions/runs/47905950616) passed | Reuse |
| Historical successful signed test | [47254563026](https://github.com/toshio2011/mihon-nooir/actions/runs/47254563026), older source; not integrated candidate | Reuse workflow/key identity, not APK as latest |
| Integrated signed test | [47977174330](https://github.com/toshio2011/mihon-nooir/actions/runs/47977174330), attempt 2 passed every step; [signed APK artifact 16142687712](https://github.com/toshio2011/mihon-nooir/actions/runs/47977174330/artifacts/16142687712) | Owner physical test; backup first |
| Integrated Windows acceptance | [47890266792](https://github.com/toshio2011/mihon-nooir/actions/runs/47890266792) passed isolated native tests, evidence only | Reuse evidence; no blanket rerun |
| Windows package provenance | [47961520884](https://github.com/toshio2011/mihon-nooir/actions/runs/47961520884) passed crosswalk, not distribution clearance | Reuse exact matches |
| Windows runtime/source and native notices | [47956848528](https://github.com/toshio2011/mihon-nooir/actions/runs/47956848528), [47988616563](https://github.com/toshio2011/mihon-nooir/actions/runs/47988616563), [47990424863](https://github.com/toshio2011/mihon-nooir/actions/runs/47990424863) passed | Consolidate retained source/notice materials; review applicability and remaining generated declaration/shaded/native obligations |
| Windows precollected delivery materials | [48000007288](https://github.com/toshio2011/mihon-nooir/actions/runs/48000007288) passed, artifact 16141360093 | Reuse; reconcile with final package |
| Windows UI-only experiment | [48019170334](https://github.com/toshio2011/mihon-nooir/actions/runs/48019170334) passed, artifact 16148013703; **rejected for owner testing** because it requires PowerShell, another download and the original backend | Retain dependency/launcher evidence only; no further app-only delivery attempts |
| Final Windows package | Portable QA recipe and gated delivery workflow prepared ([recipe](../desktop/backend-repair/build-portable-nooir-windows-qa.sh), [workflow](../.github/workflows/deliver-nooir-windows-portable.yml)); not compiled or delivered yet | Resolve and record actual distribution review for bundled runtime, generated declarations, shaded/native dependencies and matching durable source in `desktop/backend-repair/distribution-review/PORTABLE-REVIEW.json`. This triggers one intended final build, direct EXE launch with no external Java, persistence and exact package/source/notice checks. Do not fabricate approval or rerun evidence-only workflow |
| Physical acceptance and official release | Owner reports Android looks good so far and marked all ten hands-on smoke-test items complete (install over existing app, extension search, online reading, downloading, Resume, XTC/XTCH export, fullscreen preview, local save, device transfer and backup creation). MangaK 502 reproduced outside the app. Full legacy restore/migration acceptance and Windows physical acceptance remain open | Focus on Windows delivery; separately authorize release |

### What caused the delay and how to avoid it

The additional protected signing environment was introduced for this candidate, unlike the prior successful workflow. The initial new branch was rejected; the reused branch also failed before execution. Owner screenshot subsequently confirmed the environment allowed only main. Owner added the exact reused signing branch and approved deployment; attempt 2 passed all steps. The previously successful workflow did not declare the protected environment. Do not confuse this with a broken signing key or change application identity. Existing repository protection must be respected. Owner approval for candidate signing is not the same as GitHub environment authorization.

On Windows, multiple evidence-only rebuilds proved isolated functionality but discarded the binary and matching generated source. Additional distribution checks were then needed for the repaired backend and its actual runtime/third-party components. Preserve matching evidence and output together in the final authorized packaging run. Prior releases and passed tests are valuable baselines, not proof of all licensing obligations for changed components.

### Immediate handoff

- Android: signed test APKs now available from [artifact 16142687712](https://github.com/toshio2011/mihon-nooir/actions/runs/47977174330/artifacts/16142687712), SHA-256 `82b0e5c04b27ae67aaffc5dfa0e5ac0fcb33d7790e03f40ce2e16df7fc589e36`, expires 2026-12-15 06:48:19 UTC. Existing branch `release-candidate/nooir-hub-v1.0.22-preview-fix-20261204`, workflow head `aa61739f197ab0cc2cbd16dbcd0f3abc0c4191ac`, frozen app ca23f00. Owner added exact branch authorization and approved deployment in existing protected environment. All five signed variants matched the official certificate and permission set; Android 16 official v1.0.22 to same-version test candidate upgrade retained UID 10216. Owner smoke-test checklist complete as recorded above; exhaustive real-library migration and legacy restore acceptance remain pending; backup first. No new key, no replacement app, no public release. Reuse this now-proven workflow for subsequent candidate deliveries with exact-source gates and reviewer approval.
- Windows: use accepted wrapper and pinned source; targeted notices for ICU, libjpeg-turbo, Expat, Wuffs and DNG SDK were collected (artifact 16136932151, digest `5be14be5ebe8c1e72b115b3784c1fd7e89331492a4a51ba8ab5bc4cd1b75b59c`). All five have explicit source notice/license material; this is not a complete binary-linkage or legal clearance determination. Precollected materials consolidation [48000007288](https://github.com/toshio2011/mihon-nooir/actions/runs/48000007288) passed; artifact 16141360093 SHA-256 `9fd9ceae623405c0ec30d85f68f37d99d569cca19ded63446ee52bfda4904104`. Close specific remaining obligations, including the bundled backend runtime, then deliver the self-contained portable ZIP rather than another general evidence-only build. The external-Java wrapper and UI-only PowerShell bootstrap are internal experiments, not acceptable user-facing builds. Reuse existing portable packaging and runtime provenance; do not weaken isolation or trust to meet this requirement.
- Deliver both test builds before starting the next feature cycle. If a blocker cannot be removed with available permissions, say so explicitly rather than reporting artificial progress.

Detailed history and exact artifact/source identities: [Windows and integrated delivery notes](../desktop/backend-repair/LOCAL_WINDOWS_TEST_BUILD.md). Keep this playbook as the concise entry point; when future releases begin, refresh the current checkpoint but retain permanent compatibility rules.
