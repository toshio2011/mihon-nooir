# Integrated 1.0.22 test delivery checkpoint — 2026-12-02

**Not released or approved for installation.** Frozen application commit `b150026b4d74898f69534d5be381b5df3c7ae118` (#182). Android source is unchanged from the previously verified #182 baseline. No version bump, publishing, key access or production trust change.

| Acceptance | Exact evidence |
| --- | --- |
| Android build + emulator instrumentation | [46805810604](https://github.com/toshio2011/mihon-nooir/actions/runs/46805810604), successful; long PDF job skipped |
| Android debug-only artifacts | 15569421364, never install over stable |
| Android signing preflight | [46824654437](https://github.com/toshio2011/mihon-nooir/actions/runs/46824654437), successful against exact frozen APK artifact 15569421364 and published stable checksums; five variants, same package/version, no added permissions; exact delivery gate rejected missing variant and synthetic added permission; [evidence 15576887792](https://github.com/toshio2011/mihon-nooir/actions/runs/46824654437/artifacts/15576887792) |
| Compose actual GUI, export, decoded preview, packaged updater and Windows launch | [46805810628](https://github.com/toshio2011/mihon-nooir/actions/runs/46805810628), successful; ordinary official-backend archive 15569266589 |
| Actual isolated patched Windows persistence and normal exits | [46805810618](https://github.com/toshio2011/mihon-nooir/actions/runs/46805810618), successful |
| Exact patched backend native migration and rollback | [46705979439](https://github.com/toshio2011/mihon-nooir/actions/runs/46705979439), 18/18 completed cycles across six architectures |
| Exact backend notice and dependency inventory | [46787378635](https://github.com/toshio2011/mihon-nooir/actions/runs/46787378635), successful artifact 15560562217 |
| Complete modified tracked-source archive, notices and checksums | [46821330104](https://github.com/toshio2011/mihon-nooir/actions/runs/46821330104), successful at evidence commit `91d50b62`; [review-only artifact 15575626857](https://github.com/toshio2011/mihon-nooir/actions/runs/46821330104/artifacts/15575626857), expires 2026-12-16 |
| Exact Windows bundled Java inventory | [46829350493](https://github.com/toshio2011/mihon-nooir/actions/runs/46829350493), both jobs successful; private Java 21.0.13.1 image (243 notice-pattern files) and Eclipse Adoptium backend JDK 21.0.13.1 (244); JVM DLLs identical, private vendor field absent; [evidence 15579645807](https://github.com/toshio2011/mihon-nooir/actions/runs/46829350493/artifacts/15579645807) |
| Independent final source reconstruction | [46798461500](https://github.com/toshio2011/mihon-nooir/actions/runs/46798461500), successful |
| Ordinary unpatched native regression | [46805810610](https://github.com/toshio2011/mihon-nooir/actions/runs/46805810610), failed macOS x64 known multipart race; do not suppress |

## Remaining acceptance gates

1. **Owner review and approval of signing**: review the inactive workflow template and upgrade contract in this directory; configure the protected signing environment with required reviewers and approved execution ref. Never share a private key in a chat, place it in source, or expose it to PR workflows. Explicit manual confirmation is required; the template is not executable in its current location. Use the frozen source, compare certificates to official v1.0.22, verify checksums, package identity and permissions, and require successful same-version in-place emulator installation with UID retained. A physical-library test is still necessary.
2. **Backend distribution**: separately review all applicable license terms and corresponding-source/notice obligations for the exact repaired server, regenerated Android stub, transitive dependencies and bundled Java runtime. Evidence from #179 and #180 is not legal clearance. The exact candidate digest is `2257819dedbbec1b381a11bd9e1463ee150a829b763796e2b90ccf5a9d88abd1`; no substitute binary may inherit its trust. Preserve the exact source recipe, source patch, license and provenance. Do not distribute the QA-only JAR before review.
3. **Combined candidate**: once authorized, stage only verified exact bytes, identify the Android signer and SHA256SUMS, identify the Windows archive and backend digest, include explicit isolated-directory instructions and required source/notice materials. Repeat extracted patched Windows acceptance with final package bytes. Keep normal user data and the ordinary official cache untouched. Do not publish a public release or overwrite v1.0.22.
4. **Physical device testing**: back up the installed Android library, install over it only when the stable signer and package-manager check passed, never uninstall or clear data. On Windows use a new explicitly marked QA directory, with a synthetic library or copied backup only. Test real reader gestures, extension/source compatibility, backup roundtrip and device transfer. No claim of physical acceptance from CI.

The owner can review the evidence and decide whether to approve candidate-only signing and distribution. All preflight work deliberately avoids those actions.

## Concrete completion criteria

The source review package is verified. This is evidence completion, not completion of the installable Android/Windows handoff.

| Deliverable | Present state | Required completion evidence |
| --- | --- | --- |
| Android update APK | Signing preflight passed; stable-key build not run | Owner-authorized signing, published-certificate match, all APK checksums and successful same-version in-place emulator upgrade |
| Windows application archive | Verified ordinary-backend candidate artifact 15569266589 | Final chosen package must identify whether it uses the official backend or the exact repaired backend; do not substitute the ordinary archive for a repaired bundle |
| Repaired Windows bundle | Isolated packaged persistence verified in QA | Resolve applicable source/notices/dependency/stub/runtime obligations, stage exact binary, then repeat extracted final-byte acceptance |
| Source review materials | Verified artifact 15575626857, SHA-256 `99aaa910a022cf72e58f47f8bbba4ce5d264a48bf11da4b18cd9aebab247e142` | Preserve with the final reviewed delivery materials before artifact expiry; no blanket compliance claim |
| Combined test handoff | Not assembled | Android and Windows exact identities, SHA256SUMS, required source/notice materials, isolated Windows launch instructions, Android backup/upgrade steps and a physical test checklist |

Windows artifact 15569266589 outer ZIP SHA-256 is `e8f979025d8b516495f38c9a47698e6aaeeaa15ead8efc611a0ec69bbcd8c334`; it expires 2027-03-02. This is the Actions artifact identity, not an inner executable digest. The repaired backend identity remains `2257819dedbbec1b381a11bd9e1463ee150a829b763796e2b90ccf5a9d88abd1`.

Signing approval is distinct from public publishing and backend distribution review. No physical installation or real-library acceptance has been performed by this evidence update.

## Latest verified review materials (2 December 2026)

The application candidate remains frozen. Keep these exact evidence artifacts with the eventual handoff; the following hashes identify the **outer Actions ZIPs**, not individual inner files. All three expire on 16 December 2026.

| Evidence | Artifact ID | SHA-256 |
| --- | --- | --- |
| [Frozen Android preflight](https://github.com/toshio2011/mihon-nooir/actions/runs/46824654437/artifacts/15576887792) | 15576887792 | `555bc2a2630c3f2b730982501000a343277c93d5e696b4d946d7cce300cfa30e` |
| [Renewed verified backend source review](https://github.com/toshio2011/mihon-nooir/actions/runs/46829350493/artifacts/15579476290) | 15579476290 | `c7885e08bd388de45a8057d01b1ff2f1b3aabc224eace9efd0fc9713589d70a6` |
| [Exact Windows Java runtime inventory](https://github.com/toshio2011/mihon-nooir/actions/runs/46829350493/artifacts/15579645807) | 15579645807 | `1cb8515d2361ba694244aa0f71a38576ec8a6fce0eb7959da7ffa123f2a24fb5` |

Runtime notice counts and matching JVM DLL bytes are evidence, not a complete runtime provenance determination, complete attribution list or legal clearance. The private runtime's vendor field is missing; do not infer it solely from the matching component. The actual signed APK and final repaired Windows bundle do not yet exist as accepted delivery artifacts.

### Execution boundary

Do not keep running equivalent metadata-only preflights as a substitute for delivery. The next actionable Android step is the owner-controlled activation and manual dispatch of the reviewed signing template on an approved protected ref, with the required protected environment and stable signing credentials. The required manual input is `SIGN-ISOLATED-1.0.22`. Do not use a pull-request trigger, downgrade environment protections, or expose credentials. Wait for actual signed-upgrade acceptance before giving an APK to the tester. Windows requires resolution of the remaining source, notice, SDK stub, runtime and third-party distribution obligations and exact final-package acceptance. No public release is authorized by this checkpoint.
