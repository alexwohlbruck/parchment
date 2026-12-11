# Self-hosted navigation speech models

## Which models are practical for short navigation prompts on unspecified hardware?

### Takeaway

Research checked 2026-10-26 against official publisher repositories, model cards, and papers. **Recommendation/inference:** audition Pocket TTS and Kokoro as the CPU baseline; add Chatterbox Nano as an English challenger. Keep Qwen3-TTS as an optional GPU backend. No model was installed, timed, or listened to during this research; “more natural” remains an audition criterion, not a measured result.

### Cited Findings

- **Pocket TTS:** official current README describes CPU inference, streaming, voice cloning, 100M parameters, approximately 200ms first audio, approximately 6× real-time on a MacBook Air M4 CPU, and two CPU cores. These are publisher claims, not Barrelman/container benchmarks. It now lists English, French, German, Portuguese, Italian, Spanish, and Dutch. The same README announces October 2026 English models of 18.2M, 6.9M, and 1.9M parameters, decoder included, and claims up to 25× real-time on one thread. — [Official README](https://raw.githubusercontent.com/kyutai-labs/pocket-tts/main/README.md); [October 20 announcement](https://kyutai.org/blog/2026-10-20-pocket-tts-small/)
- **Pocket source discrepancy:** the official model card still reports six languages, and Kyutai's overview says five languages were added to English in April; the current GitHub README additionally lists Dutch. Treat Dutch as newly documented and verify the pinned release/config before exposing it. The Hugging Face page requires login to review access conditions; raw model-card fetch returned HTTP 401. — [Model card](https://huggingface.co/kyutai/pocket-tts); [Publisher overview](https://kyutai.org/tts/)
- **Pocket deployment:** an upstream Dockerfile exists and runs the CLI. The README documents CPU-only PyTorch installation and warns that ordinary Linux installation can otherwise download unnecessary CUDA packages. GPU benefit is hardware-dependent; it is not needed for the baseline. — [Dockerfile](https://raw.githubusercontent.com/kyutai-labs/pocket-tts/main/Dockerfile); [Installation/runtime documentation](https://github.com/kyutai-labs/pocket-tts)
- **Kokoro:** 82M parameters; official weights are described as production-deployable. Its inference example uses `KPipeline`, a selected voice, and yielded audio at 24kHz; installation includes espeak-ng. No comparable short-prompt CPU latency measurement was established here. — [Official model card](https://huggingface.co/hexgrad/Kokoro-82M); [Official inference library](https://github.com/hexgrad/kokoro)
- **Kokoro languages:** published voices cover US/UK English, Spanish, French, Hindi, Italian, Japanese, Brazilian Portuguese, and Mandarin Chinese: eight languages, nine language/accent codes. The publisher warns that non-English support can be thin because of G2P and training-data limitations, with some languages represented by very few voices. — [Official voice inventory](https://huggingface.co/hexgrad/Kokoro-82M/blob/main/VOICES.md)
- **Chatterbox family:** current official README lists original English Chatterbox at 500M, English Turbo at 350M with a single-step speech decoder, English Nano at 110M, and Multilingual V3 at 500M with 23+ languages. Nano explicitly targets CPU and claims 3× real-time on eight cores. Original/Multilingual examples allow `cpu`, `cuda`, or `mps`; Turbo's example uses CUDA. Nano uses the Turbo class with `nano=True` and explicitly supports CPU. Turbo/Nano examples require a reference voice clip. The README's sub-200ms statement advertises Resemble's hosted service; **do not attribute that figure to self-hosted Turbo**. — [Official README](https://raw.githubusercontent.com/resemble-ai/chatterbox/master/README.md)
- **Qwen3-TTS:** released January 22, 2026, in 0.6B and 1.7B variants. CustomVoice supplies nine preset speakers; Base clones a reference; 1.7B additionally offers instruction control/VoiceDesign. Ten languages: Chinese, English, Japanese, Korean, German, French, Russian, Portuguese, Spanish, Italian. Official examples use CUDA/bfloat16/FlashAttention. The “less than 96GB RAM” instruction concerns compiling FlashAttention, **not** a model inference RAM requirement. — [Official model matrix and quickstart](https://raw.githubusercontent.com/QwenLM/Qwen3-TTS/main/README.md)
- **Qwen latency:** authors report first-packet emission of 97ms for their streaming design. This is not an end-to-end navigation request benchmark, a CPU benchmark, or proof that a chosen Python endpoint streams automatically. — [Authors' technical report](https://arxiv.org/abs/2601.15621)
- **F5-TTS:** official v1 base update dates March 12, 2025; upstream documents NVIDIA/AMD/Intel GPU and Apple Silicon setups, Docker inference, and community ONNX/MLX implementations. Its standard base models are English/Chinese; community language models are separate artifacts. CPU support in alternate implementations does not establish useful CPU latency for the official pipeline. — [Official README](https://github.com/SWivid/F5-TTS); [Official base model repository](https://huggingface.co/SWivid/F5-TTS)
- **XTTS/Coqui:** XTTS-v2 supports 17 languages, 24kHz audio, and voice cloning from a six-second reference. Languages: English, Spanish, French, German, Italian, Portuguese, Polish, Turkish, Russian, Dutch, Czech, Arabic, Chinese, Japanese, Hungarian, Korean, Hindi. — [Publisher model card](https://huggingface.co/coqui/XTTS-v2)
- **Coqui maintenance:** Idiap's continuation explicitly calls the original repository unmaintained, publishes `coqui-tts`, documents CPU/CUDA/ROCm installs and CPU Docker images, and repeats XTTS's streaming claim of <200ms without establishing CPU navigation latency. Do not install obsolete `TTS` merely because old tutorials use it. — [Maintainer README](https://raw.githubusercontent.com/idiap/coqui-ai-TTS/dev/README.md)
- **CosyVoice 3:** relevant secondary GPU audition candidate, 0.5B, nine languages (Chinese, English, Japanese, Korean, German, Spanish, French, Italian, Russian), 18+ Chinese dialects/accents, text/audio streaming, and pronunciation inpainting with Chinese Pinyin/English CMU phonemes. Authors claim latency as low as 150ms; hardware/container latency is unverified here. — [Official project](https://github.com/QwenAudio/CosyVoice); [Official weights](https://huggingface.co/FunAudioLLM/Fun-CosyVoice3-0.5B-2512)

### Inferences

- CPU-first ranking for an audition: Pocket standard 100M alongside Kokoro; Nano next if English and enough cores; Pocket Small as a separately tested low-resource option. Do not assume the smallest model preserves pronunciation or naturalness. This ranking follows model size and documented runtime intent, not a cross-model benchmark.
- Qwen 0.6B CustomVoice is a more bounded first GPU trial than a 1.7B voice-design workflow: fixed voices avoid needing cloning enrollment in the serving path. Its published GPU-oriented examples and model size make it a poor unconditional CPU default. CPU execution may be possible; useful CPU latency was not verified.
- A separate resident speech container is practical for isolating Python/model dependencies from Barrelman's Bun runtime. Upstream Docker availability helps packaging; it does not mean a stable, secure production HTTP API is included.
- Short-prompt quality needs exact-word adherence and street-name pronunciation, not just expressive demos. Laugh/cough tags, emotion control, cloning, and long narration are not necessary for navigation.

### Gaps

- Host CPU, architecture, RAM, GPU/VRAM, Docker platform, CPU quota and concurrent users are unspecified. No defensible fixed RAM/VRAM minimum or navigation p95 latency can be assigned.
- No matched official benchmark across these models for 3–15-word navigation instructions on the same CPU/GPU was located. Real-time factor measures throughput relative to output duration; it does not equal time to first audible audio or cold-start latency.
- Full current Chatterbox Multilingual V3 language/artifact inventory and all Pocket Small checkpoint licenses were not audited independently. Pin and inspect the exact artifacts before shipping those variants.

## Which code, weight, and voice licenses permit commercial deployment?

### Takeaway

**Recommendation/inference:** prefer permissively licensed artifacts whose code, weights, and selected voice are all documented. A permissive repository license does not override restrictions on downloaded models or voice references. License descriptions below summarize publisher text, not a legal opinion.

### Cited Findings

- **Chatterbox:** official Turbo and Nano model cards label their weights MIT. The source repository also carries MIT. This supports a commercial candidate, subject to preserving required notices and rights to the chosen reference voice. — [Turbo weights](https://huggingface.co/ResembleAI/chatterbox-turbo); [Nano weights](https://huggingface.co/ResembleAI/chatterbox-nano); [Source license](https://github.com/resemble-ai/chatterbox/blob/master/LICENSE)
- **Qwen3-TTS:** official 0.6B CustomVoice weights are Apache-2.0; the authors state that models and tokenizers are released under Apache-2.0. — [Weight card](https://huggingface.co/Qwen/Qwen3-TTS-12Hz-0.6B-CustomVoice); [Technical report](https://arxiv.org/abs/2601.15621)
- **Kokoro:** weights and inference repository are Apache-2.0; publisher explicitly welcomes commercial deployment. — [Weights](https://huggingface.co/hexgrad/Kokoro-82M); [Code](https://github.com/hexgrad/kokoro)
- **Pocket:** code is MIT, but the **current official model card labels weights CC-BY-4.0**. Earlier launch prose says MIT; do not use that older shorthand to describe current weights as MIT. CC-BY is attribution-based, not a noncommercial license; retain provenance/license notices for pinned weights. — [Current weights](https://huggingface.co/kyutai/pocket-tts); [Code license](https://github.com/kyutai-labs/pocket-tts/blob/main/LICENSE); [Earlier launch wording](https://kyutai.org/pocket-tts-technical-report/)
- **Pocket voices:** official voice catalog mixes licenses: volunteer `voice-donations/` is CC0, VCTK is CC-BY-4.0, and Expresso is CC-BY-NC-4.0/noncommercial. A permissive model does not make every bundled/example voice commercially usable. — [Publisher voice catalog and licenses](https://huggingface.co/kyutai/tts-voices)
- **F5:** MIT code, but official pretrained weights are CC-BY-NC because of Emilia training data; model metadata specifies CC-BY-NC-4.0. — [Explicit upstream explanation](https://github.com/SWivid/F5-TTS#license); [Weight card](https://huggingface.co/SWivid/F5-TTS)
- **XTTS-v2:** Coqui Public Model License explicitly permits only noncommercial use of both model **and outputs**. Idiap's MPL-2.0 library and CPU images do not relicense XTTS weights. — [Actual model license](https://huggingface.co/coqui/XTTS-v2/raw/main/LICENSE.txt); [Library license badge](https://github.com/idiap/coqui-ai-TTS)
- **CosyVoice 3:** official weight card identifies Apache-2.0. — [0.5B weights](https://huggingface.co/FunAudioLLM/Fun-CosyVoice3-0.5B-2512)
- **Piper:** current upstream engine is GPL-3.0, not the legacy MIT engine. Voice-specific MODEL_CARD files contain separate terms; upstream warns that voices can be restrictive. GPL is not a blanket commercial-use ban. — [Current engine](https://github.com/OHF-Voice/piper1-gpl); [Voice licensing instructions](https://raw.githubusercontent.com/OHF-Voice/piper1-gpl/main/docs/VOICES.md)
- **Fish Speech, current nuance:** October 13, 2026 Community License allows limited commercial use below aggregate annual revenue of USD 500,000, requires separate agreement for defined Hosted Services regardless of revenue, and requires “Built with Fish Audio” attribution. It exempts certain product-generated speech from Hosted Service classification. S2-Pro weights remain separately Research licensed. Do not repeat old blanket statements that every current Fish model is simply noncommercial. — [Current agreement](https://raw.githubusercontent.com/fishaudio/fish-speech/main/LICENSE); [Publisher's artifact distinction](https://github.com/fishaudio/fish-speech)
- **Supertonic:** archived official README distinguishes MIT sample code from OpenRAIL-M model weights. — [Upstream license section](https://github.com/supertone-oss-archive/supertonic#license)

### Inferences

- For a commercial Pocket audition, select a CC0 donated voice or a separately consented reference, record its identity/revision, and provide weight attribution. Avoid Expresso references. A generic “MIT TTS” label would misdescribe this combination.
- Exclude official F5/XTTS weights from the commercial default unless separately licensed. Retraining F5 or adopting a third-party retrain requires a separate provenance/license audit and falls outside this research.
- Fish may permit product-controlled navigation speech for a qualifying small business; a reusable general-purpose TTS endpoint raises additional Hosted Service questions. Prefer Apache/MIT/CC-BY candidates to avoid revenue and service-scope constraints.
- Keeping a GPL engine in a sidecar does not itself settle distribution obligations; inspect the actual packaging/distribution model if selecting Piper.

### Gaps

- No rights audit of a specific production speaker, voice-reference recording, or final Docker image's transitive dependencies was performed. No commercial side agreement was assumed for any candidate.

## What should be selected, deferred, or excluded for the Barrelman/Parchment capability?

### Takeaway

**Engineering recommendation:** build a model-independent self-hosted capability around a CPU audition winner, retain browser speech as fallback, and offer GPU speech as an explicit deployment profile. This is an architecture proposal, not a description of implemented behavior.

### Cited Findings

- **Exclude Supertonic from the maintained shortlist:** official repository now redirects to `supertone-oss-archive` and explicitly says development/support ended, with no updates, bug fixes, or security patches. It remains an ONNX/on-device alternative technically, but this directly fails the maintained-source preference. — [Archive notice](https://github.com/supertone-oss-archive/supertonic)
- **Keep Piper as a reference/fallback candidate:** official project describes local neural speech, ONNX voice models and a web server, has broad language coverage, and currently asks for maintainers. Do not claim it is archived or commercially forbidden. — [Engine](https://github.com/OHF-Voice/piper1-gpl); [Voice/language inventory](https://raw.githubusercontent.com/OHF-Voice/piper1-gpl/main/docs/VOICES.md)

### Inferences

1. **CPU baseline:** audition Pocket 100M and Kokoro with identical navigation texts. Pocket has the strongest explicit CPU streaming story; Kokoro offers small fixed-voice synthesis with permissive weights. Choose by intelligibility, pronunciation and measured latency on deployment hardware, not parameter count alone.
2. **English challengers:** evaluate Chatterbox Nano, then Pocket Small if compute is constrained. Nano's published eight-core result cannot be transferred to a two-core VM; Pocket Small's new release should not replace the larger model without quality testing.
3. **Optional GPU:** Qwen3-TTS 0.6B CustomVoice first; compare 1.7B only if the quality gain justifies resources. Turbo is an English alternative; CosyVoice 3 is useful where its multilingual/pronunciation features matter. Defer original 500M Chatterbox and other larger expressive models until the smaller options fail the audition.
4. **Exclude from default:** F5 and XTTS for official-weight commercial restrictions; Supertonic for ended maintenance; Fish for custom license/service restrictions and an unnecessary compatibility burden. These are fit decisions, not universal quality judgments.
5. **Container contract:** long-lived model process, internal network endpoint, explicit backend/model/voice/language identity, supported-language discovery, readiness after warm-up, bounded input and concurrency, request cancellation/timeouts, audio response and consistent errors. Persist pinned model artifacts in a cache volume; prepare weights before navigation needs them. Separate optional CUDA deployment from the CPU image.
6. **Reusable Parchment capability:** keep navigation-specific text generation outside the generic synthesis adapter. The navigation layer can prefetch upcoming instructions and cancel obsolete playback; the TTS adapter can serve other modules. Cache by normalized exact text, locale, voice, model revision and synthesis settings. Model updates must invalidate audio caches.
7. **Fallback policy:** use browser speech when sidecar is disabled/unreachable, locale unsupported, readiness incomplete, or the request exceeds its deadline. Prevent late sidecar audio and fallback audio from both speaking. A server-side sidecar still requires connectivity from the device; browser fallback remains necessary for that deployment.
8. **Acceptance audition:** test short/long street names, numbered routes, units, ordinals, abbreviations, exits, roundabouts and mixed-language names; verify exact spoken words, clipping, invented words, pauses and consistency. Measure cold start separately from warm request-to-first-byte, first-audible-audio, complete-audio latency, p50/p95, memory, CPU and simultaneous requests. Repeat under Docker CPU limits and actual client/network playback. No numeric acceptance threshold is assumed without the navigation timing budget.

### Gaps

- No implementation, code change, Linear update, paid service, or app benchmark was performed. Which voice sounds best and whether CPU synthesis meets the navigation deadline remain empirical decisions.
- Browser Speech API behavior and the existing Parchment/Barrelman integration were outside this model-research assignment; the fallback and adapter details above require repository-specific validation by the implementation owner.
