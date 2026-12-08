# Pinned native graphics provenance (review only)

Skiko v0.9.4.2 at 6178234dc78389b25728d5abf4cb11d71dae8831 pins `dependencies.skia=m132-a00c390e98-1`. The [publisher build tag](https://github.com/JetBrains/skia-pack/tree/m132-a00c390e98-1) resolves to 1f06eeb21dfccf56d3293da49935a6b6f6db9113. Its checkout script extracts the Skia revision from the version and clones JetBrains/skia; the revision resolves to [a00c390e98b1a8741f11774c742ff60d767365ac](https://github.com/JetBrains/skia/tree/a00c390e98b1a8741f11774c742ff60d767365ac).

Exact retained source blobs, re-fetched and checked:
- skia-LICENSE.txt: e32636d5668d51ca7a938ae6cef93c795c656d7c (BSD-style).
- skia-DEPS.txt: 16d496c2b7a20905a699b88c995364bc0fc79a4b.

Publisher recipe reviewed at exact commit:
- [build.py](https://github.com/JetBrains/skia-pack/blob/1f06eeb21dfccf56d3293da49935a6b6f6db9113/script/build.py), blob 94f14a69f04cd2921d43b367131ac00f09427339.
- [archive.py](https://github.com/JetBrains/skia-pack/blob/1f06eeb21dfccf56d3293da49935a6b6f6db9113/script/archive.py), blob fb8037bb0990c17d9ecc9cdb45d026e6d0602b5f.
- [checkout.py](https://github.com/JetBrains/skia-pack/blob/1f06eeb21dfccf56d3293da49935a6b6f6db9113/script/checkout.py), blob 656631348984cf38a4d1f55e3d64be0b025888b5.

The Windows release recipe builds skia and modules with Direct3D and non-system configurations for expat, libjpeg-turbo, libpng, libwebp, zlib, FreeType, HarfBuzz and ICU; enables skottie and HarfBuzz PDF subsetting. The publisher archive includes ICU data and selected dependency notices. These build flags and DEPS pins identify review candidates, not a complete assertion of which code is linked into the delivered DLL. Collect exact publisher notices and pinned dependencies, including ICU data notices; resolve linked/shaded component obligations before distributing. Skiko Apache-2.0 alone is not sufficient. No executable bytes added.

Previous exact Skiko Maven JAR and extracted native member verification in 47890266792 remains valid for those bytes. Recheck final package against those identities. No application code change or redistribution clearance.
