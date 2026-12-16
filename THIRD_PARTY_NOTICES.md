# Third-party notices and provenance

Verified 2026-12-16. This document covers the speech AAR used by the phone build, keyword model assets, and existing ding bundle. It does **not** select a license for Hey Genie's own application code. Third-party licenses apply to their respective components only; application copyright is retained.

## Verification status: known runtime notice gaps addressed

The inspected AAR's retained payloads are byte-identical to an official upstream release, and the keyword model identities are verified below. The exact static ONNX Runtime ZIP was downloaded and checksum-verified; it carries no LICENSE/NOTICE files beyond the source notices preserved separately here. The JNI ELF identifies Android NDK r30 build 16248370, for which the exact tagged toolchain's full NOTICE and exception-bearing LLVM runtime licenses have now been preserved. No concrete additional missing redistribution text was identified in this bounded primary-source inspection. Remaining uncertainty is complete source-to-binary correspondence and build-specific component inclusion, not an identified absent notice text. This is an engineering provenance/notice record, not a legal certification.

## sherpa-onnx 2.0.1

- Project: <https://github.com/k2-fsa/sherpa-onnx>.
- Source tag `v2.0.1` resolved to commit `af2d8d81dbfa61c4cea4c568da78f3982edca005`.
- Apache License 2.0: [verbatim upstream LICENSE](licenses/sherpa-onnx/LICENSE).
- Copyright attribution includes Xiaomi Corporation and the upstream contributors; for example, the versioned `keyword-spotter.cc` bears `Copyright (c) 2023-2024 Xiaomi Corporation`.
- Official artifact: <https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.1/sherpa-onnx-static-link-onnxruntime-2.0.1.aar>.
- Official artifact SHA-256: `07e042d97f3a6bd5b7fe74d4eef0513dc01a714b16c15a903250095aba43a575`; downloaded bytes matched the GitHub release API digest.
- Local modification: repackaged to retain only `arm64-v8a`; other ABIs were omitted. The six retained non-directory entries, including `classes.jar`, manifest, metadata, and native library, match the corresponding official AAR entries byte-for-byte. No native/code modification was observed.
- Retained `classes.jar` SHA-256: `0ee4991c56c19ef5a8a573b01891193d7298ffe7ebcc68f42b944361d8869d93`.
- Retained `jni/arm64-v8a/libsherpa-onnx-jni.so` SHA-256: `491b1b6e287fdfe5e0e1ffa918f5e5556299cb14bea7b7b8a0c19468f4156193`.

### ONNX Runtime and native source dependencies

The versioned sherpa build scripts select ONNX Runtime `1.28.2` for Android arm64 static linking. The selected prebuilt dependency is:

<https://github.com/csukuangfj/onnxruntime-libs/releases/download/v1.28.2/onnxruntime-android-arm64-v8a-static_lib-1.28.2.zip>

The 229,052,542-byte package was downloaded and its SHA-256 verified as `bc68410f35f13df82c260830bf476ee5565f5efd0ec7622297829a929613c6c0`, matching the source pin and release API digest. Its 53 ZIP entries contain headers and `lib/libonnxruntime.a`, with **no LICENSE, NOTICE, copyright-manifest, README, or version-metadata files** to preserve separately. Header copyright/license declarations identify Microsoft/MIT. The complete primary-source license and third-party notices below accompany the binary dependency instead. The ONNX Runtime primary source tag resolves to commit `33ca9628233dc8f002435e868d4c2e9f82766ca1`; the inspected JNI also contains the `1.28.2` version literal. No code from the archive was executed.

Preserved upstream files:

| Component / source selection | Preserved terms |
| --- | --- |
| ONNX Runtime 1.28.2 | [MIT LICENSE](licenses/onnxruntime/LICENSE), [complete upstream ThirdPartyNotices.txt](licenses/onnxruntime/ThirdPartyNotices.txt) |
| kaldi-native-fbank 1.22.4 | [LICENSE](licenses/kaldi-native-fbank/LICENSE) |
| kaldi-decoder 0.3.0 | [LICENSE](licenses/kaldi-decoder/LICENSE) |
| simple-sentencepiece 0.7 | [LICENSE](licenses/simple-sentencepiece/LICENSE) |
| hclust-cpp 2026-02-25 | [LICENSE, including original copyright and binary redistribution conditions](licenses/hclust-cpp/LICENSE) |
| nlohmann/json 3.12.0 | [LICENSE.MIT](licenses/json/LICENSE.MIT) |
| utf8proc 2.12.0 | [LICENSE.md](licenses/utf8proc/LICENSE.md) |
| kaldifst 1.8.0 | [LICENSE](licenses/kaldifst/LICENSE) |
| OpenFst 1.8.5-2026-07-09 fork | [COPYING](licenses/openfst/COPYING) |
| KissFFT commit febd4caeed32e33ad8b2e0bb5ea77542c40f18ec | [COPYING](licenses/kissfft/COPYING), [BSD-3-Clause text](licenses/kissfft/LICENSES/BSD-3-Clause) |
| Eigen 5.0.1 | See preserved files under [licenses/eigen/](licenses/eigen/) and the provenance manifest; no assertion that every source-file exception has been inventoried |

These selections come from the pinned sherpa source and its pinned dependency CMake manifests. They identify the intended source dependency graph, not an independently reconstructed native link map. No inference is made that every project listed in ONNX Runtime's broad upstream third-party notice file is present in this Android binary.

### Android NDK r30 / LLVM native runtimes

Static parsing of the inspected JNI ELF found:

- `.note.android.ident`: Android API `21`, NDK `r30`, build `16248370`.
- GNU build ID: `00dde531b31a1540cfc3b5deaac048f911194c19`; `.comment` is absent/stripped.
- Dynamic dependencies: `libandroid.so`, `liblog.so`, `libm.so`, `libdl.so`, and `libc.so`; no `libc++_shared.so`. The `__ndk1` namespace is present, consistent with statically linked Android libc++ runtime code. These observations do not identify every contributing object file.

The [official NDK r30 release](https://github.com/android/ndk/releases/tag/r30) identifies version `30.0.16248370` and compiler `clang-r574158c`, matching the ELF's NDK/build values. The exact [NDK-r30-tagged compiler prebuilt](https://android.googlesource.com/platform/prebuilts/clang/host/linux-x86/+/refs/tags/ndk-r30/clang-r574158c/) carries the preserved [full NOTICE](licenses/android-ndk-r30/NOTICE), [AndroidVersion.txt](licenses/android-ndk-r30/AndroidVersion.txt), and [clang_source_info.md](licenses/android-ndk-r30/clang_source_info.md). The source-info file identifies upstream base revision `2d287f51eff2a5fbf84458a33f7fb2493cf67965` plus Android patches.

Complete, unmodified license texts from that identified base revision are also retained for [libc++](licenses/llvm-project/libcxx/LICENSE.TXT), [libc++abi](licenses/llvm-project/libcxxabi/LICENSE.TXT), [libunwind](licenses/llvm-project/libunwind/LICENSE.TXT), [compiler-rt](licenses/llvm-project/compiler-rt/LICENSE.TXT), and [LLVM](licenses/llvm-project/llvm/LICENSE.TXT). They retain **Apache 2.0 WITH LLVM Exceptions**, including the embedded-object exception, and any additional/historical terms present in each original file. The tagged patched-toolchain NOTICE is retained alongside them, rather than assuming unpatched source alone describes the shipped toolchain. This does not relicense application code or assert that all host-toolchain components named in the broad NOTICE are embedded in the APK.

## Keyword spotting model

- Model: `sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01`.
- Primary distribution: <https://github.com/k2-fsa/sherpa-onnx/releases/download/kws-models/sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01.tar.bz2>.
- Downloaded archive SHA-256: `f170013b4716e41b62b9bfd809687c207cef798ef9bc6534d524e17af9b6561a`. The release API had no digest for this older asset; this is an observed download hash, not an upstream-published checksum.
- The archive's [original model README](licenses/kws-model/README.upstream.md) declares Apache License 2.0 and links to its [pkufool ModelScope source](https://www.modelscope.cn/pkufool/sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01). The model card credits GigaSpeech XL training data and icefall training.
- [Full Apache 2.0 terms](licenses/kws-model/LICENSE) are reproduced from sherpa's identical standard license text to accompany the model card's explicit declaration; the model archive itself contains no separate LICENSE/NOTICE file.
- All three bundled int8 ONNX models and `tokens.txt` match their archive entries byte-for-byte. `MODEL-README.md` also matches upstream `README.md`. The custom `keywords.txt` differs from the upstream example and is an application-specific wake-word configuration; the model weights were not changed.

| Bundled asset under `genie/src/main/assets/kws/` | SHA-256 |
| --- | --- |
| decoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx | `e40ff43297abe815e8898494c17e71bba2152d9d40fa3eb803f75d0f7533329a` |
| encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx | `1e721676515bcd42a186979733981213c66c80db680e1cc582dfedf3be76e678` |
| joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx | `eae9da0c7e1e6c6a3f4cc42d167899c388f6c6701b94cb96320e4f55df79624c` |
| tokens.txt | `fd2ded4050a55d2b1578870ba8697d02371980217806b7558bd0a5cc60f3ba53` |

No GigaSpeech training audio is distributed by this repository. This statement is not a separate dataset-rights assessment.

## ding

The existing `genie/src/main/assets/ding/` bundle identifies upstream <https://github.com/YusufCeng1z/ding>, commit `33a854c`, and retains its [MIT license and Copyright (c) 2026 Yusuf Cengiz](genie/src/main/assets/ding/LICENSE). The existing notice is unchanged. Its pinned JavaScript SHA-256 is `929226bdcbc34133f2e8e58e62fec11ef84f008805962d34fff9166fd5e4feaf`.

## Distribution requirements and remaining uncertainty

**Concrete notice gaps found by this inspection:** the original AAR/ORT ZIP carry no redistribution notices themselves; those external source/runtime texts are now preserved here, including the full ONNX Runtime third-party notices and matched NDK/LLVM exception-bearing notices. No additional specifically identified missing text remains from this inspection. Preserve these unmodified notices and applicable source references with distributions. Repository-root files are not automatically APK assets, so APK packaging must explicitly include the notice materials as well.

**Remaining provenance uncertainty:** upstream release identity and retained binary bytes are verified, but a full reproducible source-to-binary/native link-map reconstruction was not performed. The toolchain's LLVM base plus patch list is identified, not independently rebuilt. This limitation is not itself evidence of an absent license grant, missing notice, or incompatible application license. Reassess the notice inventory whenever the AAR, toolchain, or dependency version changes.

For source-only distribution, a reviewed build may fetch the existing official AAR URL above with mandatory checksum verification rather than checking a repackaged AAR into source/history. That does not remove obligations for an APK embedding the library. Build/fetch and asset-packaging changes are outside this notice-only task and are not asserted verified here.

Exact upstream notice URLs, observed content hashes, archive-inspection results, and ELF evidence are recorded in [licenses/PROVENANCE.json](licenses/PROVENANCE.json). No application license grant is implied by these third-party notices.
