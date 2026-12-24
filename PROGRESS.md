# PROGRESS

| المرحلة | الحالة | آخر تحديث | آخر بناء ناجح |
| --- | --- | --- | --- |
| 0 الهيكل والبناء | منتهية | 2026-12-20 | نجح بناء CI وعمل APK على الهاتف |
| 1 المحادثة النصية وLLMBackend | منتهية الشيفرة | 2026-12-20 | — |
| 2 الصوت (STT وTTS) وكشف اللغة | منتهية (أكّدها المستخدم) | 2026-12-20 | — |
| 3 جهات الاتصال وواتساب | الشيفرة جاهزة، بانتظار بناء CI وتجربة الهاتف | 2026-12-20 | — |
| 4 مساعد النظام | الشيفرة جاهزة، بانتظار بناء CI وتجربة الهاتف | 2026-12-20 | — |
| 5 منفّذ مهام الجهاز | منتهية (أكّدها المستخدم) | 2026-12-20 | — |
| 6 الموجّه القاعدي والأوامر دون إنترنت | منتهية (أكّدها المستخدم: نجحت الاختبارات والتشغيل على الهاتف) | 2026-12-20 | — |
| 7 مقارنة النماذج | منتهية: لا مرشح يبلغ العتبات؛ القرار: M=Qwen3 0.6B وL=Qwen3 1.7B مع تأكيد كل استدعاء من النموذج، وS بلا نموذج | 2026-12-20 | — |
| 8 المحرك المحلي | نجح بناء CI، وتجربة الهاتف لم تُؤكَّد | 2026-12-22 | Build APK #23 |
| 9 الصقل والأمان | نجح بناء CI، وتجربة الهاتف لم تُؤكَّد | 2026-12-22 | Build APK #23 |
| 10 الذاكرة الشخصية والإشعارات والأداة | أُكمل الباقي عدا whisper، بانتظار الرفع وCI والهاتف | 2026-12-22 | — |

## ملفات المرحلة 2
- voice: SpeechInput.kt, SpeechOutput.kt
- lang: LanguageDetector.kt (+ LanguageDetectorTest.kt)
- ui: MessageText.kt, Theme.kt, Icons.kt (جديدة)؛ ChatScreen/ChatViewModel/ChatModels/SettingsScreen (معدّلة)
- data/SettingsStore.kt (speakReplies وmemoryTier)، MainActivity.kt، AndroidManifest.xml (RECORD_AUDIO وqueries)
- res: strings.xml بنسختيه، app/build.gradle.kts (versionCode 3، توقيع debug ثابت)
- debug.keystore في جذر المشروع (كلمة المرور android)

## ملفات المرحلة 3
- lang: TextNormalizer.kt, Transliterator.kt (جديدة)
- contacts: ContactMatcher.kt (نقي: المطابقة والقرار وكلمات «نفسي»)، ContactResolver.kt (ContactsContract)
- actions: PhoneNumbers.kt, WhatsAppLinks.kt, WhatsAppFlow.kt (نقية)؛ WhatsAppLauncher.kt, WhatsAppModule.kt (أندرويد)
- ai: WhatsAppRules.kt (BasicRuleRouter: أمر «أرسل» فقط)؛ ToolRouter.kt (تحقق الهاتف عبر PhoneNumbers)
- ui: PendingCards.kt (جديدة)؛ ChatViewModel/ChatModels/MessageText/ChatScreen (معدّلة)
- data/SettingsStore.kt (يطبّق FlowSettings)، MainActivity.kt (attach)، AndroidManifest.xml (READ_CONTACTS وqueries)
- res: strings.xml بنسختيه، app/build.gradle.kts (versionCode 4)
- اختبارات جديدة: TextNormalizerTest, TransliteratorTest, PhoneNumbersTest, WhatsAppLinksTest, ContactMatcherTest, WhatsAppRulesTest, WhatsAppFlowTest
- تحقق محلي: 188 اختبار وحدة ناجحاً (مترجم Kotlin 2.0.21 المرفق مع Gradle، ومشروعك على 1.9.24). الفئات التي تعتمد على أندرويد/Compose لم تُترجَم محلياً، لكن ChatViewModel جُرّب بمحاكيات صغيرة لـ Compose وأظهر التدفق كاملاً (اختيار، معاينة، تأكيد، إلغاء، صلاحية، رفض).

## ملفات المرحلة 4
- assistant: CustomVoiceInteractionService.kt, CustomVoiceInteractionSessionService.kt, CustomVoiceInteractionSession.kt, CustomRecognitionService.kt, AssistantSetup.kt (أندرويد), AssistantStatus.kt (نقي)
- AssistActivity.kt (جديدة)، res/xml/voice_interaction_service.xml (جديد)
- ui: AssistantSetupScreen.kt (جديدة)؛ SettingsScreen.kt (زر «المساعد الافتراضي»)
- MainActivity.kt (open وثلاث شاشات: محادثة، إعدادات، إعداد المساعد)، SettingsStore.kt (onboardingDone)، AndroidManifest.xml، strings.xml بنسختيه، build.gradle.kts (versionCode 5)
- اختبار جديد: AssistantStatusTest (194 اختبار وحدة ناجحاً محلياً). الخدمات والواجهة لم تُترجَم محلياً؛ التحقق عبر CI والهاتف.
- المسار الاحتياطي: AssistActivity تستقبل ASSIST وVOICE_COMMAND. إن لم تُفتح الواجهة بالضغط المطوّل على جهازك فدوّن ذلك هنا.

## ملفات المرحلة 6
- ai: TimeRules.kt (جديد: الساعة، والمدد، والتكرار)؛ DeviceRules.kt (أُعيدت كتابته وتوسيعه)؛ RuleRouter.kt (DefaultRuleRouter يحل محل BasicRuleRouter)؛ WhatsAppRules.kt (حُذف BasicRuleRouter منه فقط)
- actions/DeviceFlow.kt: مطابقة الاسم تجرّب أيضاً حذف «ل» البادئة (مع «ب») في المكالمات
- ui: ChatModels.kt (ChatMessage.lang)، LocaleContext.kt (forLanguage)، ChatViewModel.kt (replyLang وpendingLang)، ChatScreen.kt (الرسائل والبطاقات بلغة الأمر)
- اختبار جديد: RuleRouterTest (18 اختباراً تغطي كل أداة بالعربية والإنجليزية بأكثر من 10 عبارات لكل منها، مع 34 حالة سلبية)
- تحقق محلي: 212 اختبار وحدة ناجحاً. ملفات ui لم تُترجَم محلياً؛ التحقق عبر CI والهاتف.

## ملفات المرحلة 7
- eval/: commands.jsonl (102 أمراً: 53 عربي منها 21 مصري، و49 إنجليزي، و22 حالة سلبية)، tools.json (نسخة من ToolSchemas.kt)، candidates.json، evallib.py (المطالبات وقواعد GBNF والتحليل والتحقق والمطابقة)، fetch_models.py، run_eval.py، run_all.py، score.py، needle_eval.py (اختياري)، check_tools_sync.py، selftest.py، make_finetune.py، finetune/finetune_functiongemma.ipynb
- .github/workflows/eval.yml (workflow_dispatch فقط، لا يدخل في بناء APK)
- app/src/main/assets/models.json (افتراضات مؤقتة بحقول فارغة حتى يُشغَّل التقييم)
- لم يُعدَّل أي ملف من كود التطبيق ولا من اختباراته. لم تُعد المرحلة 6 للاختبار بطلب المستخدم.
- التحقق هنا: selftest.py وcheck_tools_sync.py على مصادر المرحلة 6 الفعلية، واختبار run_eval.py على خادم وهمي. لم يُشغَّل llama.cpp ولا أي نموذج حقيقي (بيئة الوكيل لا تصل إلى Hugging Face).

## ملفات المرحلة 8، الخطوة 1
- app/src/main/cpp/CMakeLists.txt، app/src/main/cpp/llama_jni.cpp
- app/src/main/java/com/personal/assistant/local/NativeLlama.kt، CpuFeatures.kt
- app/src/test/java/com/personal/assistant/local/CpuFeaturesTest.kt
- app/build.gradle.kts (معدَّل)، .github/workflows/build.yml (مستبدَل)، app/src/main/assets/models.json (assistant_prefix)
- third_party/llama.cpp (submodule على 18e1bd7e513971330432b4d0f5b217cf5237dbc1): يُضاف بأوامر git لا بالأرشيف.

## ملفات المرحلة 8، الخطوة 2
- جديدة (main): data/MiniJson.kt؛ ai/GrammarBuilder.kt، LocalPrompts.kt، ToolCallParsers.kt، ToolCallFixups.kt، LocalBackend.kt؛ local/MemoryPolicy.kt، TextEngine.kt، ModelCatalog.kt، ModelFiles.kt، ModelDownloader.kt، MemoryProbe.kt، LocalModelManager.kt، LocalEngine.kt، LocalModels.kt؛ ui/ModelSection.kt، DiagnosticsScreen.kt
- معدّلة: ai/LLMBackend.kt (ModelIssue)، ai/AgentClient.kt (ModelUnavailable، ToolCallFixups)، data/SettingsStore.kt (allowMobileDownload)، ui/ChatModels.kt، ChatViewModel.kt، ChatScreen.kt (شارة)، MessageText.kt، PendingCards.kt، SettingsScreen.kt، MainActivity.kt (onTrimMemory وشاشة التشخيص)، AndroidManifest.xml (INTERNET وACCESS_NETWORK_STATE)، strings.xml بنسختيه، app/build.gradle.kts (versionCode 9 / 0.8.0)
- اختبارات جديدة: MiniJsonTest، MemoryPolicyTest، ModelCatalogTest، ModelFilesTest، ModelDownloaderTest، GrammarBuilderTest، LocalPromptsTest، ToolCallParsersTest، ToolCallFixupsTest، LocalBackendTest؛ موارد ذهبية في app/src/test/resources/anvo/؛ eval/make_goldens.py
- تحقق محلي: 307 اختبار وحدة ناجحاً. ملفات أندرويد/Compose لم تُترجَم هنا؛ التحقق عبر CI والهاتف.

- إصلاح 1: app/src/test/java/com/personal/assistant/local/TestHttpServer.kt (جديد)، ModelDownloaderTest.kt (حُذف استيراد com.sun).

## ملفات المرحلة 9
- جديدة: ConfirmationGate.kt، ChatLog.kt، CrashMarker.kt، Phase9Test.kt، SafetyTest.kt

## ملفات المرحلة 10
- جديدة: memory/MemoryRules.kt، memory/PersonalMemory.kt، MemoryTest.kt

- AppShortcut.kt، ReminderRules.kt، AnvoWidget.kt وموارده، Phase10RulesTest.kt

- notify/Notifications.kt، AnvoNotificationListener.kt، NotificationsTest.kt. المؤجل للمرحلة 11: whisper.cpp

## المرحلة 12 (ويسبر)
الشيفرة مكتوبة (2026-12-22)، بانتظار CI وتجربة الهاتف. التفاصيل في HANDOFF.md.

## 0.23.0 — Batch 6 (ideas 39, 56, 47)

Hijri date, occasions and contact birthdays; adhan alerts; share or export the conversation (text, Markdown, PDF).
Written without an Android SDK or Kotlin compiler: batches 3 to 6 are not compiled and their tests not run.

## 0.24.0 — Batch 7 (ideas 33, 29, 30)

Self check screen, signed release workflow (release.yml, RELEASE.md, CHANGELOG.md), update check button.
Not compiled; neither workflow has run.

## 0.25.0 — Batch 8 (ideas 114, 125, 122, 120)

Privacy and security section, erase all data (data/DataWipe.kt, data/AndroidWipe.kt), notification types (notify/Channels.kt), settings search (features/SettingsSearch.kt), SettingsToolsTest.
Not compiled and tests not run: no Kotlin compiler here. Checked: resources in both languages, R references, bracket balance, and a Java copy of the search matching.

## 0.28.0 — Batch 11 (ideas 38, 55)

features/Money.kt (budget.txt, debts.txt, optional 4th column in expenses.txt), features/AndroidShare.kt (CSV share), MoneyTest.

## 0.29.0 — Batch 12 (ideas 106, 67, 119, 118, 107, 68, 46)

memory/Guard.kt, MemoryContext.kt, MemoryDesk.kt (about.txt), LlmRequest.context (on-device only), MemoryTest.

## 0.30.0 — Batch 13 (ideas 9, 32, 31, 63, 108)

learning/ (Learning.kt, Clarifier.kt, CrashLog.kt), AnvoApp.kt, LearningTest.

## 0.31.0 — Batch 14 (ideas 99, 101, 100, 69, 65, 23; 94 partly)

net/PrivacyFilter.kt, net/Records.kt (actions.txt, quota.txt), net/Services.kt, PrivacyFilterTest, OutboundTest.
Not compiled and tests not run: no Kotlin compiler and no network here.
Left: local-model pass of the filter (99); skill import checking (94, there is no import feature yet); a picker screen for model and thinking level (65).

## 0.32.0 — Batch 15, part 1 (ideas 43, 98)

data/ChatTree.kt (chats/<id>.tree), ChatTreeTest. Not compiled and tests not run.
Left: idea 41 (several chats at once): needs per-chat state in ChatViewModel.

## 0.33.0 — Batch 16, part 1 (ideas 6; 11 already there)

features/Macros.kt (macros.txt), MacrosTest. Not compiled and tests not run.
Idea 95 added (features/CalendarEdit.kt, AndroidCalendarEditor.kt, CalendarEditTest). Not compiled.
Idea 36 added (SettingsStore.continuousVoice, SpeechOutput.onCompleted, ChatScreen). Not compiled.
Idea 53 added (data/AutoBackup.kt, BackupSchedule.kt). Not compiled.
Idea 54 added (features/Places.kt, AndroidPlaces.kt, ui/PlaceRequests.kt). Not compiled.
Idea 102 added, experimental (voice/BargeIn.kt, BargeGate.kt). Not compiled.
Batch 16 ideas all written; needs CI build and phone tests.

## 0.43.0 — Idea 152: thinking steps

The cloud model's reasoning (`reasoning`, `reasoning_content` or a leading `<think>` block) is shown folded above the answer; not saved, spoken or sent back.
net/Services.kt, ChatModels.kt, ChatViewModel.kt, ChatScreen.kt, OutboundTest.
Cloud and resource tests passed with a local kotlinc; the Android UI files are not compiled and nothing was tried on a phone.

## 0.44.0 — Idea 175: model in a user folder

Optional, Android 11+, uses "all files access". The model is moved (SHA-256 and a test load before the original goes) and llama.cpp reads it there. Markers stay in the app.
local/ModelFolder.kt, LocalModelManager, LocalModels, ModelFiles, ModelSection, ModelFolderTest.
ModelFolder and file tests passed locally; the UI, LocalEngine and LocalModels are not compiled here; reading from the folder is untried on a phone.

## 0.45.0 — the local model shows no word (not fixed yet)

On the phone nothing appears until the 150 s limit. Added: reading progress under the mark, and on timeout the
numbers in Diagnostics. llama_jni.cpp, NativeLlama, LocalEngine, ReadingProgress, ThinkingRow, DiagnosticsScreen.
Not compiled here.

Also in 0.45.0, a temporary live log (remove once the model answers):
A bug icon in the top bar opens the app's own logcat. ui/DebugLogScreen.kt, local/Trace.kt, lines in LocalEngine.
Not compiled here.
