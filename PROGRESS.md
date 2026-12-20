# PROGRESS

| المرحلة | الحالة | آخر تحديث | آخر بناء ناجح |
| --- | --- | --- | --- |
| 0 الهيكل والبناء | منتهية | 2026-12-20 | نجح بناء CI وعمل APK على الهاتف |
| 1 المحادثة النصية وLLMBackend | جارية (الشيفرة جاهزة، بانتظار بناء CI وتجربة الهاتف) | 2026-12-20 | — |
| 2–10 | لم تبدأ | — | — |

## ملفات المرحلة 1
- ai: LLMBackend.kt, NoModelBackend.kt, AgentClient.kt, RuleRouter.kt (العقد فقط), SystemPrompts.kt, ToolSchemas.kt, ToolRouter.kt
- data: SettingsStore.kt
- ui: ChatScreen.kt, ChatViewModel.kt, ChatModels.kt, SettingsScreen.kt, LocaleContext.kt
- MainActivity.kt (معدّل)، AndroidManifest.xml (adjustResize)، strings.xml بنسختيه
- app/build.gradle.kts وgradle/libs.versions.toml (إضافة security-crypto وviewmodel-compose وcoroutines)
- test: FakeBackend.kt, ToolRouterTest.kt, AgentClientTest.kt
