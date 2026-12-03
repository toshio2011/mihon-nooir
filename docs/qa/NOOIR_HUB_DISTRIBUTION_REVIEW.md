# Nooir Hub distribution review and owner handoff

Status: review-only, not permission to distribute. Engineering acceptance for the selected isolated candidate is recorded in [NOOIR_HUB_DELIVERY_CHECKPOINT.md](NOOIR_HUB_DELIVERY_CHECKPOINT.md). Do not restart completed QA merely to update documentation.

## Exact source and licensing boundaries

| Component | Verified reference | Remaining distribution action |
| --- | --- | --- |
| Nooir integration overlay | [MIT LICENSE at frozen rebrand commit](https://github.com/toshio2011/mihon-nooir/blob/fbfbb2885c9a35af1298ee894642bcb0e4179856/LICENSE), blob b412e4997986a2b652eb72ab09d749973623e04a | Retain copyright and permission notices, exact integration source and source revision. |
| Mihon Android base | [Apache 2.0 LICENSE at exact pinned revision](https://github.com/mihonapp/mihon/blob/feadad5e1e2bf638be6e2ca317d11657b09d4596/LICENSE), blob d9a10c0d8e868ebf8da0b3dc95bb0be634c34bfe; pin from [config](https://github.com/toshio2011/mihon-nooir/blob/fbfbb2885c9a35af1298ee894642bcb0e4179856/config/mihon-upstream.sha) | Preserve applicable upstream notices, mark modified files, retain original attribution and review bundled Android dependencies. MIT overlay license does not replace Mihon's upstream terms. |
| MangaPoint | [Retained MIT notice](https://github.com/toshio2011/mihon-nooir/blob/fbfbb2885c9a35af1298ee894642bcb0e4179856/LICENSES/MANGAPOINT-MIT.txt) | Preserve existing credit and notice. |
| Suwayomi server | [MPL 2.0 at pinned source](https://github.com/Suwayomi/Suwayomi-Server/blob/40bc5da57820324ed0ae724cbbc020cc4673b594/LICENSE); [matching three-file source review](https://github.com/toshio2011/mihon-nooir/actions/runs/47100608862) | Retain MPL notices and provide the exact corresponding covered source to recipients, with a durable, accessible source location disclosed with the binary. Review artifact retention is not a release distribution method. |
| Generated Android compatibility declarations | Pinned AOSP framework source commit 34a1b9c951c38537ab96b69bc308f6e0884823f5; API signature SHA-256 6d47e06890825e07701ab909a2d0d0dd9ce70e2110358b1df353379aa2c38418; exact Metalava input/normalization/compile provenance in matching source review | Confirm applicable licenses for the retained API declarations and generator output; retain appropriate notices. Do not assume all AOSP material is Apache-2.0 or redistribute the old SDK prebuilt by default. |
| Java private jpackage runtime and separate backend Java | Older accepted archive inventory shows 21.0.13.1, identical JVM DLL bytes, backend vendor Eclipse Adoptium; private runtime vendor field absent. Actual integrated QA package is freshly built, not that older archive. | Capture exact final release metadata, runtime file identities, actual legal files and matching vendor source/build materials for both runtimes; verify redistribution terms. Do not use the older inventory as exact final-package proof. |
| Desktop and server dependencies | Resolved runtime graphs, notice inventory, and exact backend archive provenance in #179/#180 | Map all shipped components to licenses, copyright/notice files, source obligations and final package paths. Preserve distinct notices even when names collide. |

Authoritative reference texts: [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0), [MPL 2.0 sections 3.1–3.4](https://www.mozilla.org/en-US/MPL/2.0/), [AOSP license guidance](https://source.android.com/docs/setup/contribute/licenses), [Eclipse Temurin project licensing](https://projects.eclipse.org/projects/adoptium.temurin). These are license references, not a legal opinion or blanket clearance.

## Freeze the actual delivery inputs

Before any candidate is made available outside the disposable runner, record the exact Android and Windows source commit(s), the actual backend SHA-256, archive and inner-file checksums, matching source archive SHA-256, exact runtime build/vendor and source location(s), and a component-by-component notice/source manifest. Confirm the rebuilt package retains upstream license and attribution notices; ensure source recipients can access the corresponding version. If the binary differs from the one tested, verify the new binary and package. Preserve the production trust policy until an explicitly reviewed exact backend digest is approved. Do not use an arbitrary digest, bypass signing, or overwrite the user's ordinary library in diagnostic QA.

The source-generated backend review artifacts from successful run 47100608862 are Windows 15716282384 (SHA-256 39faf2385d374547f4cf67a7f237abedfb9d2e4e9dd326cfea1c4db2c11f90bf) and Linux 15714458838 (SHA-256 7e42eadb4dacf7f2702424d7c378f32b4ff64a4d04bd68c7988f0ce400fdcb9a). They contain the tested modified tracked tree and all normalized Java compile inputs. They expire after 14 days; they do not contain runnable packages.

## Two decisions required to proceed

- Owner review and acceptance of actual distribution terms and final source/notices package. If not established, keep the patched Windows candidate runner-only. A legal or licensing specialist can resolve uncertain component obligations.
- Authorized protected Android signing: use the inactive [signing template](nooir-hub-signing.workflow.yml) and [upgrade test](verify-nooir-hub-upgrade.sh) via the owner-controlled procedure in the delivery checkpoint. Do not share private signing keys in chat, bypass protected environment controls, or install debug APKs over stable. Verify signed variants and emulator upgrade before real-device acceptance.

Only after these gates and exact package checks pass should paired candidate downloads be staged. No public release, version bump, new features or further speculative QA is authorized by this review document.
