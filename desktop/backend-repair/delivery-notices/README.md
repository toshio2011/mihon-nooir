# Windows native attribution material

Exact upstream source snapshots for the previously verified Skiko 0.9.4.2 Windows x64 publisher artifact (SHA-256 fc6b476a4f46659f95390f4c65ad547ecafb6c10c177e0a45d5f6d1db12203ec). The older packaged inventory found zero notice-pattern entries in the two Skiko JARs; preserve upstream notices separately instead of assuming notices are already present.

| Retained file | Source | Git blob |
| --- | --- | --- |
| Skiko-0.9.4.2-LICENSE.txt | [JetBrains/skiko/LICENSE](https://github.com/JetBrains/skiko/blob/6178234dc78389b25728d5abf4cb11d71dae8831/LICENSE) | `261eeb9e9f8b2b4b0d119366dda99c6fd7d35c64` |
| Skiko-0.9.4.2-NOTICE.txt | [JetBrains/skiko/NOTICE](https://github.com/JetBrains/skiko/blob/6178234dc78389b25728d5abf4cb11d71dae8831/NOTICE) | `bc646e35dcbf08a6eb0404c88864cf26b55f9581` |
| Skia-m132-LICENSE.txt | [JetBrains/skia/LICENSE](https://github.com/JetBrains/skia/blob/a00c390e98b1a8741f11774c742ff60d767365ac/LICENSE) | `e32636d5668d51ca7a938ae6cef93c795c656d7c` |
| Skia-m132-DEPS.txt | [JetBrains/skia/DEPS](https://github.com/JetBrains/skia/blob/a00c390e98b1a8741f11774c742ff60d767365ac/DEPS) | `16d496c2b7a20905a699b88c995364bc0fc79a4b` |

Skiko tag v0.9.4.2 resolves to 6178234dc78389b25728d5abf4cb11d71dae8831. Its [Gradle properties](https://github.com/JetBrains/skiko/blob/6178234dc78389b25728d5abf4cb11d71dae8831/skiko/gradle.properties) declare `dependencies.skia=m132-a00c390e98-1`. Its [download recipe](https://github.com/JetBrains/skiko/blob/6178234dc78389b25728d5abf4cb11d71dae8831/skiko/buildSrc/src/main/kotlin/SkikoProjectContext.kt) uses the JetBrains/skia-pack release archive; the Windows x64 release asset exists at [m132-a00c390e98-1](https://github.com/JetBrains/skia-pack/releases/tag/m132-a00c390e98-1). The short Skia revision resolves to a00c390e98b1a8741f11774c742ff60d767365ac. The [JVM packaging recipe](https://github.com/JetBrains/skiko/blob/6178234dc78389b25728d5abf4cb11d71dae8831/skiko/buildSrc/src/main/kotlin/tasks/configuration/JvmTasksConfiguration.kt) includes ICU data. The pinned Skia DEPS identifies Chromium ICU revision 364118a1d9da24bb5b770ac3d762ac144d6da5a4; it also declares the revisions of libpng, libjpeg-turbo, libwebp, zlib and other potential dependencies. DEPS alone is not proof each dependency is linked into the DLL. Exact ICU license and actual release build's third-party attribution still require confirmation. No claim of complete native licensing or independently reproduced binaries.

For the final delivery stage, copy the three original license/notice text files into the recipient's third-party notices, with this provenance and the actual package inventory. Keep all existing native and shaded notices, source obligations and build identity checks. Do not include DEPS as a license or infer complete coverage from these files. This addition does not alter the running Windows workflow or its application source, does not approve executable distribution, and requires no repeated compilation.

## Supplemental publisher licenses

- SPIRV-Cross-LICENSE.txt: [upstream file](https://github.com/KhronosGroup/SPIRV-Cross/blob/b8fcf307f1f347089e3c46eb4451d27f32ebc8d3/LICENSE), exact Git blob `d645695673349e3947e8e5ae42332d0ac3164cd7`.
- TwelveMonkeys-3.15.3-LICENSE.txt: [upstream file](https://github.com/haraldk/TwelveMonkeys/blob/twelvemonkeys-3.15.3/LICENSE.txt), exact Git blob `bdff7265c88f5fa13340770d5279773af339483a`.
- JSON-java-20250517-LICENSE.txt: [upstream file](https://github.com/stleary/JSON-java/blob/20250517/LICENSE), exact Git blob `2ef9799e082fa18e62fc5f1fd5ec853e7547bb8e`.

SPIRV-Cross appears in the actual native publisher static library inventory. TwelveMonkeys and JSON-java are exact publisher-matched application dependencies. Their license text is retained separately, not inferred from POM declarations alone.
