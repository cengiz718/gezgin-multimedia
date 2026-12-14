# Gezgin Multimedia — FermataX base

This branch introduces FermataX as a pinned upstream source dependency.

- Upstream: https://github.com/chuoinho/FermataX
- Pinned upstream commit: `b9e6a091ef87a4cc100d38cf37438eb2f6b3dd5b`
- License: GPL-3.0. Preserve all upstream copyright, license, and third-party notices.
- The upstream source is mounted at `/fermatax` as a Git submodule; it is not copied over the existing CloudStream-derived project.
- `.github/workflows/fermatax-auto-apk.yml` builds the upstream mobile and Android Auto debug variants under the Gezgin Multimedia application ID and app label.

## Migration boundary

This is a safe parallel-base step, not a completed merge. The existing CloudStream-derived app and its "Programa Ekle" extension flow remain untouched on this branch. Porting or bridging that capability into FermataX requires a dedicated implementation against FermataX's addon/source interfaces, followed by build and device tests. Do not claim the two apps are already merged.

FermataX's Android Auto flavor is the foundation for the car experience. Android Auto availability still depends on the phone, head unit, Android Auto version, and applicable installation/launcher policy.
