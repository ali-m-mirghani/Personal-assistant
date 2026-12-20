# PROGRESS

| المرحلة | الحالة | آخر تحديث | آخر بناء ناجح |
| --- | --- | --- | --- |
| 0 الهيكل والبناء | منتهية | 2026-12-20 | نجح بناء CI وعمل APK على الهاتف |
| 1 المحادثة النصية وLLMBackend | منتهية الشيفرة | 2026-12-20 | — |
| 2 الصوت (STT وTTS) وكشف اللغة | الشيفرة جاهزة، بانتظار بناء CI وتجربة الهاتف | 2026-12-20 | — |
| 3–10 | لم تبدأ | — | — |

## ملفات المرحلة 2
- voice: SpeechInput.kt, SpeechOutput.kt
- lang: LanguageDetector.kt (+ LanguageDetectorTest.kt)
- ui: MessageText.kt, Theme.kt, Icons.kt (جديدة)؛ ChatScreen/ChatViewModel/ChatModels/SettingsScreen (معدّلة)
- data/SettingsStore.kt (speakReplies وmemoryTier)، MainActivity.kt، AndroidManifest.xml (RECORD_AUDIO وqueries)
- res: strings.xml بنسختيه، app/build.gradle.kts (versionCode 3، توقيع debug ثابت)
- debug.keystore في جذر المشروع (كلمة المرور android)
