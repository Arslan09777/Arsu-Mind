package app.arsumind.android.core.design

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

enum class AppLanguage(val id: String) {
    EN("EN"),
    HINGLISH("HINGLISH");

    val replyInstruction: String
        get() = when (this) {
            EN -> "Reply clearly in English unless the user explicitly asks for another language. Preserve names, technical identifiers, and code as-is."
            HINGLISH -> "Reply in Hinglish (Hindi written in Roman/Latin script only — never Devanagari), unless the user explicitly asks for another language or translation. Preserve names, technical identifiers, and code as-is."
        }

    companion object {
        fun fromId(id: String?): AppLanguage = when (id?.uppercase()) {
            "HINGLISH" -> HINGLISH
            else -> EN
        }
    }
}

@Immutable
data class AppStrings(
    val language: AppLanguage,
    val map: Map<String, String>
) {
    fun get(key: String): String = map[key] ?: EnglishStringsMap[key] ?: key
    fun fmt(key: String, vararg args: Any?): String = String.format(get(key), *args)

    // Brand & Onboarding
    val tagline get() = get("tagline")
    val langHeading get() = get("lang_heading")
    val langEnglish get() = get("lang_english")
    val langHinglish get() = get("lang_hinglish")
    val langSubtitleEn get() = get("lang_subtitle_en")
    val langSubtitleHl get() = get("lang_subtitle_hl")
    val continueBtn get() = get("continue")
    val addApiKey get() = get("add_api_key")
    val exploreOffline get() = get("explore_offline")
    val welcomePoint1Title get() = get("welcome_point1_title")
    val welcomePoint1Body get() = get("welcome_point1_body")
    val welcomePoint2Title get() = get("welcome_point2_title")
    val welcomePoint2Body get() = get("welcome_point2_body")
    val welcomePoint3Title get() = get("welcome_point3_title")
    val welcomePoint3Body get() = get("welcome_point3_body")
    val resumeSetup get() = get("resume_setup")
    val setupProviderTitle get() = get("setup_provider_title")
    val setupProviderSubtitle get() = get("setup_provider_subtitle")
    val openKeyPage get() = get("open_key_page")
    val keyFieldLabel get() = get("key_field_label")
    val keyNicknameLabel get() = get("key_nickname_label")
    val customBaseUrlLabel get() = get("custom_base_url_label")
    val customDomainPreview get() = get("custom_domain_preview")
    val testConnection get() = get("test_connection")
    val testKeyAccepted get() = get("test_key_accepted")
    val testModelsListed get() = get("test_models_listed")
    val testListLoadedUnverified get() = get("test_list_loaded_unverified")
    val testGenVerified get() = get("test_gen_verified")
    val testGenSkipped get() = get("test_gen_skipped")
    val runGenTest get() = get("run_gen_test")
    val consentTitle get() = get("consent_title")
    val consentAutoAllow get() = get("consent_auto_allow")
    val consentText get() = get("consent_text")
    val consentContext get() = get("consent_context")
    val consentImages get() = get("consent_images")
    val startChat get() = get("start_chat")
    val offlineDemoLabel get() = get("offline_demo_label")
    val offlineDemoHint get() = get("offline_demo_hint")
    val back get() = get("back")
    val skip get() = get("skip")

    // Core Chat
    val freeOnly get() = get("free_only")
    val paidAllowed get() = get("paid_allowed")
    val smartAuto get() = get("smart_auto")
    val newChat get() = get("new_chat")
    val tempChat get() = get("temp_chat")
    val tempChatBanner get() = get("temp_chat_banner")
    val tempChatDiscardTitle get() = get("temp_chat_discard_title")
    val tempChatDiscardBody get() = get("temp_chat_discard_body")
    val discard get() = get("discard")
    val stay get() = get("stay")
    val emptyHeading get() = get("empty_heading")
    val suggestion1 get() = get("suggestion_1")
    val suggestion2 get() = get("suggestion_2")
    val suggestion3 get() = get("suggestion_3")
    val askArsu get() = get("ask_arsu")
    val attachPhoto get() = get("attach_photo")
    val pickFromGallery get() = get("pick_from_gallery")
    val takePhoto get() = get("take_photo")
    val send get() = get("send")
    val stopGenerating get() = get("stop_generating")
    val tryAgain get() = get("try_again")
    val continueAnotherAi get() = get("continue_another_ai")
    val continueReply get() = get("continue_reply")
    val jumpToLatest get() = get("jump_to_latest")
    val copy get() = get("copy")
    val copied get() = get("copied")
    val retry get() = get("retry")
    val bookmark get() = get("bookmark")
    val bookmarked get() = get("bookmarked")
    val more get() = get("more")
    val editTurn get() = get("edit_turn")
    val branchChat get() = get("branch_chat")
    val alternateReply get() = get("alternate_reply")
    val share get() = get("share")
    val delete get() = get("delete")
    val cancel get() = get("cancel")
    val save get() = get("save")
    val confirm get() = get("confirm")
    val close get() = get("close")
    val refresh get() = get("refresh")
    val viewDetails get() = get("view_details")

    // Turn states
    val stateChecking get() = get("state_checking")
    val stateConnecting get() = get("state_connecting")
    val stateStreaming get() = get("state_streaming")
    val stateComplete get() = get("state_complete")
    val stateWaitingConsent get() = get("state_waiting_consent")
    val stateStopped get() = get("state_stopped")
    val stateInterrupted get() = get("state_interrupted")
    val stateBlocked get() = get("state_blocked")

    // Errors & Safety
    val keyRejected get() = get("key_rejected")
    val accessDenied get() = get("access_denied")
    val rateLimited get() = get("rate_limited")
    val offlineError get() = get("offline_error")
    val networkTimeout get() = get("network_timeout")
    val invalidInputError get() = get("invalid_input_error")
    val safetyRefusal get() = get("safety_refusal")
    val costUnknownBlocked get() = get("cost_unknown_blocked")
    val noFreeModel get() = get("no_free_model")
    val visionUnsupported get() = get("vision_unsupported")
    val imageTooLarge get() = get("image_too_large")
    val openExternalLinkTitle get() = get("open_external_link_title")
    val contextOmittedNotice get() = get("context_omitted_notice")
    val paidConfirmTitle get() = get("paid_confirm_title")
    val paidConfirmBody get() = get("paid_confirm_body")
    val allowPaidOnce get() = get("allow_paid_once")
    val strictFreeOffTitle get() = get("strict_free_off_title")
    val strictFreeOffBody get() = get("strict_free_off_body")
    val pricingSheetTitle get() = get("pricing_sheet_title")
    val pricingSheetNote get() = get("pricing_sheet_note")
    val statusVerifiedFree get() = get("status_verified_free")
    val statusLimitedFree get() = get("status_limited_free")
    val statusPaid get() = get("status_paid")
    val statusUnknown get() = get("status_unknown")
    val statusLocal get() = get("status_local")
    val sourceProvider get() = get("source_provider")
    val sourceEstimated get() = get("source_estimated")
    val sourceUnknown get() = get("source_unknown")

    // Drawer & Management
    val navSearch get() = get("nav_search")
    val navPinned get() = get("nav_pinned")
    val navRecent get() = get("nav_recent")
    val navArchived get() = get("nav_archived")
    val navTrash get() = get("nav_trash")
    val navModels get() = get("nav_models")
    val navApiKeys get() = get("nav_api_keys")
    val navUsage get() = get("nav_usage")
    val navSettings get() = get("nav_settings")
    val navAppLock get() = get("nav_app_lock")

    // Model Picker
    val tabAuto get() = get("tab_auto")
    val tabManual get() = get("tab_manual")
    val filterAll get() = get("filter_all")
    val filterVision get() = get("filter_vision")
    val filterFree get() = get("filter_free")
    val filterFavorites get() = get("filter_favorites")
    val searchModelsHint get() = get("search_models_hint")
    val manualModelIdLabel get() = get("manual_model_id_label")
    val addManualModel get() = get("add_manual_model")
    val modelRetired get() = get("model_retired")
    val autoExplainTitle get() = get("auto_explain_title")
    val autoExplainBody get() = get("auto_explain_body")

    // API Keys Screen
    val actionTest get() = get("action_test")
    val actionReconnect get() = get("action_reconnect")
    val actionEdit get() = get("action_edit")
    val actionEnable get() = get("action_enable")
    val actionDisable get() = get("action_disable")
    val revokeKeyLink get() = get("revoke_key_link")
    val keyDeleteNote get() = get("key_delete_note")
    val customHostChangedNote get() = get("custom_host_changed_note")
    val noKeysEmpty get() = get("no_keys_empty")
    val statusEnabled get() = get("status_enabled")
    val statusDisabled get() = get("status_disabled")
    val saveApiKey get() = get("save_api_key")
    val showKey get() = get("show_key")
    val hideKey get() = get("hide_key")
    val keyDuplicateError get() = get("key_duplicate_error")
    val keySavedSuccess get() = get("key_saved_success")
    val testStatusNotTested get() = get("test_status_not_tested")
    val testStatusTesting get() = get("test_status_testing")
    val testStatusValid get() = get("test_status_valid")
    val testStatusInvalid get() = get("test_status_invalid")
    val testStatusRateLimited get() = get("test_status_rate_limited")
    val testStatusNetworkError get() = get("test_status_network_error")
    val testStatusServerError get() = get("test_status_server_error")
    val testStatusAuthUnverified get() = get("test_status_auth_unverified")
    val emptyResponseError get() = get("empty_response_error")
    val selectProviderLabel get() = get("select_provider_label")
    val exportPdf get() = get("export_pdf")
    val exportExcelCsv get() = get("export_excel_csv")
    val allowContextTitle get() = get("allow_context_title")
    val allowContextBody get() = get("allow_context_body")
    val allowTextTitle get() = get("allow_text_title")
    val allowTextBody get() = get("allow_text_body")
    val allowAndSend get() = get("allow_and_send")

    // Usage Screen
    val rangeToday get() = get("range_today")
    val range7Days get() = get("range_7_days")
    val range30Days get() = get("range_30_days")
    val metricRequests get() = get("metric_requests")
    val metricFailures get() = get("metric_failures")
    val metricFirstToken get() = get("metric_first_token")
    val metricTokens get() = get("metric_tokens")
    val metricCost get() = get("metric_cost")
    val metricCredits get() = get("metric_credits")
    val metricReset get() = get("metric_reset")
    val resetCounters get() = get("reset_counters")
    val exportMetadata get() = get("export_metadata")
    val usageNote get() = get("usage_note")

    // History Screen
    val searchChatsHint get() = get("search_chats_hint")
    val renameChat get() = get("rename_chat")
    val pinChat get() = get("pin_chat")
    val unpinChat get() = get("unpin_chat")
    val archiveChat get() = get("archive_chat")
    val unarchiveChat get() = get("unarchive_chat")
    val restoreChat get() = get("restore_chat")
    val deletePermanent get() = get("delete_permanent")
    val deleteAll get() = get("delete_all")
    val deleteChatTitle get() = get("delete_chat_title")
    val emptyHistory get() = get("empty_history")
    val trashRetentionNote get() = get("trash_retention_note")
    val selectAll get() = get("select_all")

    // Settings & Security
    val settingLanguage get() = get("setting_language")
    val settingAppearance get() = get("setting_appearance")
    val appearanceSystem get() = get("appearance_system")
    val appearanceLight get() = get("appearance_light")
    val appearanceMidnight get() = get("appearance_midnight")
    val appearanceAmoled get() = get("appearance_amoled")
    val settingStrictFree get() = get("setting_strict_free")
    val settingStrictFreeSub get() = get("setting_strict_free_sub")
    val settingPrivacy get() = get("setting_privacy")
    val settingScreenshotProtect get() = get("setting_screenshot_protect")
    val settingScreenshotProtectSub get() = get("setting_screenshot_protect_sub")
    val settingAppLock get() = get("setting_app_lock")
    val settingAppLockSub get() = get("setting_app_lock_sub")
    val settingBackup get() = get("setting_backup")
    val settingStorage get() = get("setting_storage")
    val settingDiagnostics get() = get("setting_diagnostics")
    val settingAbout get() = get("setting_about")
    val localStorageLine get() = get("local_storage_line")
    val createBackup get() = get("create_backup")
    val restoreBackup get() = get("restore_backup")
    val backupPasswordLabel get() = get("backup_password_label")
    val backupIncludeImages get() = get("backup_include_images")
    val backupComplete get() = get("backup_complete")
    val backupNeverExportsKeys get() = get("backup_never_exports_keys")
    val backupWrongPassword get() = get("backup_wrong_password")
    val restoreSuccess get() = get("restore_success")
    val restoreMerge get() = get("restore_merge")
    val restoreReplace get() = get("restore_replace")
    val lockScreenTitle get() = get("lock_screen_title")
    val lockScreenSubtitle get() = get("lock_screen_subtitle")
    val unlockBtn get() = get("unlock_btn")
    val clearTempCache get() = get("clear_temp_cache")
    val clearOrphanDone get() = get("clear_orphan_done")
    val aboutDisclaimer get() = get("about_disclaimer")
    val providerPrivacyLinks get() = get("provider_privacy_links")
    val openRouterDisclosure get() = get("openrouter_disclosure")
    val nvidiaTrialNote get() = get("nvidia_trial_note")
    val deepSeekNote get() = get("deepseek_note")
    val geminiTierNote get() = get("gemini_tier_note")
    val keystoreWarning get() = get("keystore_warning")
    val resetVault get() = get("reset_vault")

    // Formatted helpers
    fun sharePhotoWith(provider: String) = fmt("share_photo_with", provider)
    fun openExternalLinkBody(domain: String) = fmt("open_external_link_body", domain)
    fun deleteAllConfirmBody(count: Int) = fmt("delete_all_confirm_body", count)
    fun contextOmittedCount(count: Int) = fmt("context_omitted_count", count)
    fun rateLimitCooldown(seconds: Long) = fmt("rate_limit_cooldown", seconds)
    fun backupPreviewSummary(chats: Int, messages: Int) = fmt("backup_preview_summary", chats, messages)
    fun autoSwitchedReason(model: String, reason: String) = fmt("auto_switched_reason", model, reason)
    fun lastSyncLabel(time: String) = fmt("last_sync_label", time)
    fun versionLine(version: String, code: Int) = fmt("version_line", version, code)

    companion object {
        fun forLanguage(language: AppLanguage): AppStrings = when (language) {
            AppLanguage.EN -> AppStrings(AppLanguage.EN, EnglishStringsMap)
            AppLanguage.HINGLISH -> AppStrings(AppLanguage.HINGLISH, HinglishStringsMap)
        }
    }
}

val EnglishStringsMap: Map<String, String> = mapOf(
    "tagline" to "Many minds. One chat.",
    "lang_heading" to "Choose your language / Apni language chuno",
    "lang_english" to "English",
    "lang_hinglish" to "Hinglish (Roman Hindi)",
    "lang_subtitle_en" to "Clean English UI and default replies",
    "lang_subtitle_hl" to "Roman Hindi UI aur default jawab",
    "continue" to "Continue",
    "add_api_key" to "Add an API key",
    "explore_offline" to "Explore offline",
    "welcome_point1_title" to "Your own API keys",
    "welcome_point1_body" to "Connect OpenRouter, Gemini, Groq, NVIDIA NIM, DeepSeek, or a custom HTTPS endpoint directly.",
    "welcome_point2_title" to "Local encrypted history",
    "welcome_point2_body" to "Chats stay encrypted on this phone. No ads, no subscriptions, no developer proxy.",
    "welcome_point3_title" to "Cloud AI processing",
    "welcome_point3_body" to "When you send a message or photo, it goes directly to the selected provider under their policies.",
    "resume_setup" to "Resume setup",
    "setup_provider_title" to "Connect an AI provider",
    "setup_provider_subtitle" to "Pick a service and add your personal API key. Keys stay encrypted in Android Keystore.",
    "open_key_page" to "Open official key page",
    "key_field_label" to "API key",
    "key_nickname_label" to "Nickname (optional)",
    "custom_base_url_label" to "HTTPS base URL",
    "custom_domain_preview" to "Destination host",
    "test_connection" to "Test connection",
    "test_key_accepted" to "Key accepted",
    "test_models_listed" to "Models listed",
    "test_list_loaded_unverified" to "List loaded, key unverified",
    "test_gen_verified" to "Generation verified",
    "test_gen_skipped" to "Generation test skipped",
    "run_gen_test" to "Verify generation (\"Reply OK\")",
    "consent_title" to "Privacy & routing consent",
    "consent_auto_allow" to "Allow this provider in Smart Auto",
    "consent_text" to "Send my current message text to this provider",
    "consent_context" to "Include relevant recent chat history",
    "consent_images" to "Allow sending attached photos when I choose this provider",
    "start_chat" to "Start chat",
    "offline_demo_label" to "Offline demo — not a live AI",
    "offline_demo_hint" to "Explore the interface safely. Add an API key anytime to chat with real AI models.",
    "back" to "Back",
    "skip" to "Skip",

    "free_only" to "Free only",
    "paid_allowed" to "Paid enabled",
    "smart_auto" to "Smart Auto",
    "new_chat" to "New chat",
    "temp_chat" to "Temporary chat",
    "temp_chat_banner" to "Local history off · Not saved to database or Trash",
    "temp_chat_discard_title" to "Leave temporary chat?",
    "temp_chat_discard_body" to "Messages and temp photos in this temporary chat will be cleared immediately.",
    "discard" to "Discard",
    "stay" to "Stay",
    "empty_heading" to "What can I help with?",
    "suggestion_1" to "Audit a website screenshot",
    "suggestion_2" to "Review my code for bugs",
    "suggestion_3" to "Write a crisp product description",
    "ask_arsu" to "Ask Arsu…",
    "attach_photo" to "Attach a photo",
    "pick_from_gallery" to "Photo library",
    "take_photo" to "Take photo",
    "send" to "Send",
    "stop_generating" to "Stop generating",
    "try_again" to "Try again",
    "continue_another_ai" to "Continue with another AI",
    "continue_reply" to "Continue reply",
    "jump_to_latest" to "Jump to latest",
    "copy" to "Copy",
    "copied" to "Copied",
    "retry" to "Retry",
    "bookmark" to "Bookmark",
    "bookmarked" to "Bookmarked",
    "more" to "More options",
    "edit_turn" to "Edit message (keep branch)",
    "branch_chat" to "Branch from here",
    "alternate_reply" to "Alternate reply",
    "share" to "Share",
    "delete" to "Delete",
    "cancel" to "Cancel",
    "save" to "Save",
    "confirm" to "Confirm",
    "close" to "Close",
    "refresh" to "Refresh",
    "view_details" to "View details",

    "state_checking" to "Checking policy…",
    "state_connecting" to "Connecting…",
    "state_streaming" to "Streaming…",
    "state_complete" to "Complete",
    "state_waiting_consent" to "Waiting for consent",
    "state_stopped" to "Stopped",
    "state_interrupted" to "Reply interrupted",
    "state_blocked" to "Blocked",

    "key_rejected" to "Key rejected",
    "access_denied" to "Access denied (check permission, region, or account)",
    "rate_limited" to "Rate limit reached",
    "offline_error" to "You appear offline. Your draft is saved.",
    "network_timeout" to "Connection timed out. Nothing was resent automatically.",
    "invalid_input_error" to "Request rejected. Check message length or image size.",
    "safety_refusal" to "Provider declined to answer this request.",
    "cost_unknown_blocked" to "Cost unknown. Nothing sent.",
    "no_free_model" to "No free model available",
    "vision_unsupported" to "Selected model does not support images. Pick a vision model.",
    "image_too_large" to "Image is too large. Resize or pick a smaller photo.",
    "open_external_link_title" to "Open external link?",
    "context_omitted_notice" to "Older messages were omitted to fit this model's context limit.",
    "paid_confirm_title" to "Confirm paid request",
    "paid_confirm_body" to "Strict Free is OFF. Confirm sending this single request to the selected paid model. External provider billing applies.",
    "allow_paid_once" to "Send once",
    "strict_free_off_title" to "Turn off Strict Free mode?",
    "strict_free_off_body" to "Only enable this if you understand your provider may charge your account. Auto mode always stays free, and Strict Free resets ON after restart.",
    "pricing_sheet_title" to "Cost & routing protection",
    "pricing_sheet_note" to "Every send, retry, test, and summary checks cost evidence before attaching your API key. App cannot guarantee zero billing on external provider accounts.",
    "status_verified_free" to "Verified free",
    "status_limited_free" to "Limited free",
    "status_paid" to "Paid",
    "status_unknown" to "Unknown",
    "status_local" to "Local",
    "source_provider" to "Provider",
    "source_estimated" to "Estimated",
    "source_unknown" to "Unknown",

    "nav_search" to "Search",
    "nav_pinned" to "Pinned chats",
    "nav_recent" to "Recent chats",
    "nav_archived" to "Archived",
    "nav_trash" to "Trash",
    "nav_models" to "Models",
    "nav_api_keys" to "API keys",
    "nav_usage" to "Usage",
    "nav_settings" to "Settings",
    "nav_app_lock" to "Lock app",

    "tab_auto" to "Auto",
    "tab_manual" to "Manual",
    "filter_all" to "All",
    "filter_vision" to "Vision",
    "filter_free" to "Free",
    "filter_favorites" to "Favorites",
    "search_models_hint" to "Search models or providers…",
    "manual_model_id_label" to "Manual model ID",
    "add_manual_model" to "Add model",
    "model_retired" to "Retired",
    "auto_explain_title" to "Smart Auto routing",
    "auto_explain_body" to "Scores eligible free models locally using task fit (40), recent success (25), speed (15), context headroom (10), and preference (10).",

    "action_test" to "Test",
    "action_reconnect" to "Reconnect",
    "action_edit" to "Edit",
    "action_enable" to "Enable",
    "action_disable" to "Disable",
    "revoke_key_link" to "Revoke on provider site",
    "key_delete_note" to "Deleting an API key never deletes your saved chats.",
    "custom_host_changed_note" to "Host changed — old key detached. Enter the key for this new host.",
    "no_keys_empty" to "No API keys added yet. Add a key to connect cloud models.",
    "status_enabled" to "Enabled",
    "status_disabled" to "Disabled",
    "save_api_key" to "Save API key",
    "show_key" to "Show API key",
    "hide_key" to "Hide API key",
    "key_duplicate_error" to "This API key is already saved for this provider.",
    "key_saved_success" to "API key saved securely.",
    "test_status_not_tested" to "Not Tested",
    "test_status_testing" to "Testing...",
    "test_status_valid" to "Valid",
    "test_status_invalid" to "Invalid",
    "test_status_rate_limited" to "Rate Limited",
    "test_status_network_error" to "Network Error",
    "test_status_server_error" to "Server Error",
    "test_status_auth_unverified" to "Authentication Unverified",
    "empty_response_error" to "Provider returned an empty response.",
    "select_provider_label" to "Provider",
    "export_pdf" to "Export PDF",
    "export_excel_csv" to "Export Excel (.csv)",
    "allow_context_title" to "Allow chat history for follow-ups?",
    "allow_context_body" to "To reply continuously with context, this provider needs permission to receive earlier messages in this chat.",
    "allow_text_title" to "Allow sending text?",
    "allow_text_body" to "Enable text sending permission for this provider so ARSU Mind can send your message.",
    "allow_and_send" to "Allow & send",

    "range_today" to "Today",
    "range_7_days" to "7 days",
    "range_30_days" to "30 days",
    "metric_requests" to "Requests",
    "metric_failures" to "Failures",
    "metric_first_token" to "First token",
    "metric_tokens" to "Tokens",
    "metric_cost" to "Est. cost",
    "metric_credits" to "Credits",
    "metric_reset" to "Quota reset",
    "reset_counters" to "Reset local counters",
    "export_metadata" to "Export metadata JSON",
    "usage_note" to "Unknown values are never shown as 0. Shared quota groups are not double-counted across multiple keys.",

    "search_chats_hint" to "Search titles and messages…",
    "rename_chat" to "Rename",
    "pin_chat" to "Pin",
    "unpin_chat" to "Unpin",
    "archive_chat" to "Archive",
    "unarchive_chat" to "Unarchive",
    "restore_chat" to "Restore",
    "delete_permanent" to "Delete forever",
    "delete_all" to "Delete all",
    "delete_chat_title" to "Delete this chat?",
    "empty_history" to "No chats here yet.",
    "trash_retention_note" to "Deleted chats stay in Trash for 30 days unless deleted permanently.",
    "select_all" to "Select all",

    "setting_language" to "Language",
    "setting_appearance" to "Appearance",
    "appearance_system" to "System",
    "appearance_light" to "Light",
    "appearance_midnight" to "Midnight",
    "appearance_amoled" to "AMOLED",
    "setting_strict_free" to "Strict Free mode",
    "setting_strict_free_sub" to "Blocks paid and unknown-cost requests across all paths. Resets ON on launch.",
    "setting_privacy" to "Privacy",
    "setting_screenshot_protect" to "Hide in recents & block screenshots",
    "setting_screenshot_protect_sub" to "Applies FLAG_SECURE to hide sensitive content.",
    "setting_app_lock" to "App lock",
    "setting_app_lock_sub" to "Biometric or device PIN after 1 minute in background.",
    "setting_backup" to "Backup & restore",
    "setting_storage" to "Storage & cleanup",
    "setting_diagnostics" to "Diagnostics (redacted)",
    "setting_about" to "About ARSU Mind",
    "local_storage_line" to "Your chats stay on this device.",
    "create_backup" to "Create encrypted backup",
    "restore_backup" to "Restore backup",
    "backup_password_label" to "Backup passphrase (min 8 chars)",
    "backup_include_images" to "Include saved attachments",
    "backup_complete" to "Backup complete",
    "backup_never_exports_keys" to "API keys, temporary chats, and device keys are never exported. Re-enter keys on a new phone.",
    "backup_wrong_password" to "Wrong passphrase or corrupted backup. Your current data is unchanged.",
    "restore_success" to "Restore complete",
    "restore_merge" to "Merge",
    "restore_replace" to "Replace",
    "lock_screen_title" to "ARSU Mind is locked",
    "lock_screen_subtitle" to "Authenticate to access your encrypted chats and API keys.",
    "unlock_btn" to "Unlock",
    "clear_temp_cache" to "Clean temporary cache",
    "clear_orphan_done" to "Cleanup finished",
    "about_disclaimer" to "ARSU Mind is an independent client. It is not affiliated with OpenRouter, Google, Groq, NVIDIA, or DeepSeek.",
    "provider_privacy_links" to "Provider privacy policies",
    "openrouter_disclosure" to "OpenRouter may route requests to downstream inference providers. Paid fallback arrays are never sent.",
    "nvidia_trial_note" to "NVIDIA NIM trial credits are treated as Limited free, never always-free.",
    "deepseek_note" to "Without verified free-route evidence, DeepSeek models remain blocked under Strict Free.",
    "gemini_tier_note" to "Verify your Google AI Studio project tier separately; paid billing projects are not guaranteed free.",
    "keystore_warning" to "Android Keystore key cannot be decrypted. Restore from backup or reset encrypted vault explicitly.",
    "reset_vault" to "Reset vault",

    "share_photo_with" to "Share this photo with %1\$s?",
    "open_external_link_body" to "This will open %1\$s in your browser.",
    "delete_all_confirm_body" to "Permanently delete %1\$d chats? This cannot be undone.",
    "context_omitted_count" to "%1\$d older messages omitted",
    "rate_limit_cooldown" to "Cooldown active — retry in %1\$d s",
    "backup_preview_summary" to "Verified backup: %1\$d chats, %2\$d messages",
    "auto_switched_reason" to "Switched to %1\$s · %2\$s",
    "last_sync_label" to "Last sync: %1\$s",
    "version_line" to "Version %1\$s (%2\$d)"
)

val HinglishStringsMap: Map<String, String> = mapOf(
    "tagline" to "Kai AI, ek chat.",
    "lang_heading" to "Choose your language / Apni language chuno",
    "lang_english" to "English",
    "lang_hinglish" to "Hinglish (Roman Hindi)",
    "lang_subtitle_en" to "Saaf English UI aur default replies",
    "lang_subtitle_hl" to "Roman Hindi UI aur default jawab",
    "continue" to "Aage badho",
    "add_api_key" to "API key jodo",
    "explore_offline" to "Offline dekh lo",
    "welcome_point1_title" to "Apni khud ki API keys",
    "welcome_point1_body" to "OpenRouter, Gemini, Groq, NVIDIA NIM, DeepSeek ya custom HTTPS endpoint seedha jodo.",
    "welcome_point2_title" to "Encrypted local history",
    "welcome_point2_body" to "Chats isi phone par encrypted rehti hain. Ads, subscription ya developer proxy nahi.",
    "welcome_point3_title" to "Cloud AI processing",
    "welcome_point3_body" to "Message ya photo bhejne par wo seedha chune hue provider ko unki policy ke hisaab se jaata hai.",
    "resume_setup" to "Setup poora karo",
    "setup_provider_title" to "AI provider jodo",
    "setup_provider_subtitle" to "Service chuno aur apni personal API key daalo. Keys Android Keystore mein encrypted rehti hain.",
    "open_key_page" to "Official key page kholo",
    "key_field_label" to "API key",
    "key_nickname_label" to "Nickname (optional)",
    "custom_base_url_label" to "HTTPS base URL",
    "custom_domain_preview" to "Destination host",
    "test_connection" to "Connection check karo",
    "test_key_accepted" to "Key accept ho gayi",
    "test_models_listed" to "Models list aa gayi",
    "test_list_loaded_unverified" to "List load hui, key unverified",
    "test_gen_verified" to "Generation verify ho gayi",
    "test_gen_skipped" to "Generation test skip kiya",
    "run_gen_test" to "Generation check karo (\"Reply OK\")",
    "consent_title" to "Privacy aur routing permission",
    "consent_auto_allow" to "Is provider ko Smart Auto mein allow karo",
    "consent_text" to "Mera current message text is provider ko bhejo",
    "consent_context" to "Zaroori purani chat history saath bhejo",
    "consent_images" to "Main choose karun tabhi photo is provider ko bhejo",
    "start_chat" to "Chat shuru karo",
    "offline_demo_label" to "Offline demo — asli AI nahi",
    "offline_demo_hint" to "Interface safely explore karo. Asli AI se baat karne ke liye kabhi bhi API key jodo.",
    "back" to "Peeche",
    "skip" to "Abhi nahi",

    "free_only" to "Sirf free",
    "paid_allowed" to "Paid chalu hai",
    "smart_auto" to "Smart Auto",
    "new_chat" to "Nayi chat",
    "temp_chat" to "Temporary chat",
    "temp_chat_banner" to "Local history off · Database ya Trash mein save nahi hogi",
    "temp_chat_discard_title" to "Temporary chat chhod dein?",
    "temp_chat_discard_body" to "Is temporary chat ke messages aur temp photos turant hat jaayenge.",
    "discard" to "Hata do",
    "stay" to "Yahin raho",
    "empty_heading" to "Aaj kis kaam mein madad chahiye?",
    "suggestion_1" to "Website ka screenshot dekho",
    "suggestion_2" to "Code check karo",
    "suggestion_3" to "Product description likho",
    "ask_arsu" to "Arsu se poochho…",
    "attach_photo" to "Photo jodo",
    "pick_from_gallery" to "Photo library",
    "take_photo" to "Photo lo",
    "send" to "Bhejo",
    "stop_generating" to "Jawab rok do",
    "try_again" to "Dobara try karo",
    "continue_another_ai" to "Doosre AI se aage badho",
    "continue_reply" to "Jawab aage badhao",
    "jump_to_latest" to "Latest par jao",
    "copy" to "Copy",
    "copied" to "Copy ho gaya",
    "retry" to "Retry",
    "bookmark" to "Bookmark",
    "bookmarked" to "Bookmarked",
    "more" to "Aur options",
    "edit_turn" to "Message edit karo (branch safe rahegi)",
    "branch_chat" to "Yahan se branch banao",
    "alternate_reply" to "Doosra jawab lo",
    "share" to "Share",
    "delete" to "Delete",
    "cancel" to "Cancel",
    "save" to "Save karo",
    "confirm" to "Confirm",
    "close" to "Band karo",
    "refresh" to "Refresh",
    "view_details" to "Details dekho",

    "state_checking" to "Policy check ho rahi hai…",
    "state_connecting" to "Connect ho raha hai…",
    "state_streaming" to "Jawab aa raha hai…",
    "state_complete" to "Poora hua",
    "state_waiting_consent" to "Permission ka intezaar",
    "state_stopped" to "Rok diya gaya",
    "state_interrupted" to "Jawab beech mein ruk gaya",
    "state_blocked" to "Block kiya gaya",

    "key_rejected" to "Provider ne key accept nahi ki",
    "access_denied" to "Access mana (permission, region ya account check karo)",
    "rate_limited" to "Rate limit aa gayi",
    "offline_error" to "Internet nahi dikh raha. Tumhara draft safe hai.",
    "network_timeout" to "Connection timeout ho gaya. Kuch auto-resend nahi kiya.",
    "invalid_input_error" to "Request reject hui. Message ya photo size check karo.",
    "safety_refusal" to "Provider ne is request ka jawab dene se mana kiya.",
    "cost_unknown_blocked" to "Cost clear nahi hai. Kuch nahi bheja.",
    "no_free_model" to "Abhi koi free model available nahi hai",
    "vision_unsupported" to "Yeh model photo support nahi karta. Vision model chuno.",
    "image_too_large" to "Photo bahut badi hai. Chhoti photo choose karo.",
    "open_external_link_title" to "External link kholein?",
    "context_omitted_notice" to "Model ki context limit ke liye purane messages chhode gaye.",
    "paid_confirm_title" to "Paid request confirm karo",
    "paid_confirm_body" to "Sirf free OFF hai. Kya sirf yeh ek request paid model ko bhejein? Provider ka charge lag sakta hai.",
    "allow_paid_once" to "Ek baar bhejo",
    "strict_free_off_title" to "Sirf free mode band karein?",
    "strict_free_off_body" to "Tabhi OFF karo jab provider charge ka dhyan rakh sako. Auto hamesha free rahega aur app restart par Sirf free ON ho jaayega.",
    "pricing_sheet_title" to "Cost aur routing safety",
    "pricing_sheet_note" to "Har send, retry, test aur summary API key lagane se pehle cost check karta hai. External provider billing ki zero-charge guarantee app nahi deti.",
    "status_verified_free" to "Verified free",
    "status_limited_free" to "Limited free",
    "status_paid" to "Paid",
    "status_unknown" to "Pata nahi",
    "status_local" to "Local",
    "source_provider" to "Provider",
    "source_estimated" to "Andaza",
    "source_unknown" to "Pata nahi",

    "nav_search" to "Search",
    "nav_pinned" to "Pinned chats",
    "nav_recent" to "Recent chats",
    "nav_archived" to "Archived",
    "nav_trash" to "Trash",
    "nav_models" to "Models",
    "nav_api_keys" to "API keys",
    "nav_usage" to "Usage",
    "nav_settings" to "Settings",
    "nav_app_lock" to "App lock karo",

    "tab_auto" to "Auto",
    "tab_manual" to "Manual",
    "filter_all" to "Sab",
    "filter_vision" to "Vision",
    "filter_free" to "Free",
    "filter_favorites" to "Favorites",
    "search_models_hint" to "Model ya provider search karo…",
    "manual_model_id_label" to "Manual model ID",
    "add_manual_model" to "Model jodo",
    "model_retired" to "Retired",
    "auto_explain_title" to "Smart Auto routing",
    "auto_explain_body" to "Eligible free models ko locally rank karta hai: task fit (40), recent success (25), speed (15), context (10) aur preference (10).",

    "action_test" to "Test",
    "action_reconnect" to "Reconnect",
    "action_edit" to "Edit",
    "action_enable" to "Enable",
    "action_disable" to "Disable",
    "revoke_key_link" to "Provider site par revoke karo",
    "key_delete_note" to "API key delete karne se saved chats delete nahi hoti.",
    "custom_host_changed_note" to "Host badal gaya — purani key hata di. Naye host ki key daalo.",
    "no_keys_empty" to "Abhi koi API key nahi hai. Cloud models jodne ke liye key daalo.",
    "status_enabled" to "Chalu",
    "status_disabled" to "Band",
    "save_api_key" to "API key save karo",
    "show_key" to "API key dikhao",
    "hide_key" to "API key chhupao",
    "key_duplicate_error" to "Ye API key is provider ke liye pehle se saved hai.",
    "key_saved_success" to "API key safely save ho gayi.",
    "test_status_not_tested" to "Check nahi hui",
    "test_status_testing" to "Check ho rahi hai...",
    "test_status_valid" to "Valid",
    "test_status_invalid" to "Invalid",
    "test_status_rate_limited" to "Rate Limited",
    "test_status_network_error" to "Network Error",
    "test_status_server_error" to "Server Error",
    "test_status_auth_unverified" to "Auth verify nahi hui",
    "empty_response_error" to "Provider ne khaali jawab bheja.",
    "select_provider_label" to "Provider",
    "export_pdf" to "PDF export karo",
    "export_excel_csv" to "Excel (.csv) export karo",
    "allow_context_title" to "Follow-up chat history allow karein?",
    "allow_context_body" to "Continuous chat ke liye is provider ko purane messages padhne ki permission chahiye.",
    "allow_text_title" to "Text bhejne ki permission dein?",
    "allow_text_body" to "Message bhejne ke liye is provider par text sending allow karein.",
    "allow_and_send" to "Allow karke bhejo",

    "range_today" to "Aaj",
    "range_7_days" to "7 din",
    "range_30_days" to "30 din",
    "metric_requests" to "Requests",
    "metric_failures" to "Failures",
    "metric_first_token" to "First token",
    "metric_tokens" to "Tokens",
    "metric_cost" to "Est. cost",
    "metric_credits" to "Credits",
    "metric_reset" to "Quota reset",
    "reset_counters" to "Local counters reset karo",
    "export_metadata" to "Metadata JSON export",
    "usage_note" to "Unknown values ko 0 nahi dikhaya jaata. Shared quota group ko multiple keys par double count nahi karte.",

    "search_chats_hint" to "Title aur messages search karo…",
    "rename_chat" to "Naam badlo",
    "pin_chat" to "Pin karo",
    "unpin_chat" to "Unpin karo",
    "archive_chat" to "Archive karo",
    "unarchive_chat" to "Unarchive karo",
    "restore_chat" to "Wapas lao",
    "delete_permanent" to "Hamesha delete karo",
    "delete_all" to "Sab delete karo",
    "delete_chat_title" to "Ye chat delete karein?",
    "empty_history" to "Abhi yahan koi chat nahi hai.",
    "trash_retention_note" to "Deleted chats 30 din Trash mein rehti hain, ya turant permanent delete kar sakte ho.",
    "select_all" to "Sab select karo",

    "setting_language" to "Language",
    "setting_appearance" to "Appearance",
    "appearance_system" to "System",
    "appearance_light" to "Light",
    "appearance_midnight" to "Midnight",
    "appearance_amoled" to "AMOLED",
    "setting_strict_free" to "Sirf free mode",
    "setting_strict_free_sub" to "Har path par paid aur unknown-cost requests block karta hai. Launch par ON rehta hai.",
    "setting_privacy" to "Privacy",
    "setting_screenshot_protect" to "Recents mein chhupao aur screenshot roko",
    "setting_screenshot_protect_sub" to "Sensitive content chhupane ke liye FLAG_SECURE lagata hai.",
    "setting_app_lock" to "App lock",
    "setting_app_lock_sub" to "Background ke 1 minute baad biometric ya device PIN maangega.",
    "setting_backup" to "Backup & restore",
    "setting_storage" to "Storage aur cleanup",
    "setting_diagnostics" to "Diagnostics (redacted)",
    "setting_about" to "ARSU Mind ke baare mein",
    "local_storage_line" to "Tumhari saved chats isi phone par rahengi.",
    "create_backup" to "Encrypted backup banao",
    "restore_backup" to "Backup restore karo",
    "backup_password_label" to "Backup passphrase (kam se kam 8 chars)",
    "backup_include_images" to "Saved photos bhi include karo",
    "backup_complete" to "Backup ban gaya",
    "backup_never_exports_keys" to "API keys, temporary chats aur device keys kabhi export nahi hoti. Naye phone par keys dobara daalo.",
    "backup_wrong_password" to "Galat passphrase ya corrupt backup. Purana data safe hai.",
    "restore_success" to "Restore ho gaya",
    "restore_merge" to "Merge",
    "restore_replace" to "Replace",
    "lock_screen_title" to "ARSU Mind lock hai",
    "lock_screen_subtitle" to "Encrypted chats aur API keys kholne ke liye verify karo.",
    "unlock_btn" to "Unlock karo",
    "clear_temp_cache" to "Temp cache saaf karo",
    "clear_orphan_done" to "Cleanup ho gaya",
    "about_disclaimer" to "ARSU Mind ek independent client hai. Yeh OpenRouter, Google, Groq, NVIDIA ya DeepSeek se juda nahi hai.",
    "provider_privacy_links" to "Provider privacy links",
    "openrouter_disclosure" to "OpenRouter request ko doosre inference providers ko forward kar sakta hai. Paid fallback arrays kabhi nahi bheje jaate.",
    "nvidia_trial_note" to "NVIDIA NIM trial credits ko Limited free maana jaata hai, always-free nahi.",
    "deepseek_note" to "Verified free-route evidence na mile toh DeepSeek Sirf free mein blocked rahega.",
    "gemini_tier_note" to "Apna Google AI Studio project tier alag check karo; paid billing projects free nahi maane jaate.",
    "keystore_warning" to "Android Keystore key decrypt nahi ho paayi. Backup se restore karo ya vault explicitly reset karo.",
    "reset_vault" to "Vault reset karo",

    "share_photo_with" to "Ye photo %1\$s ko bhejein?",
    "open_external_link_body" to "Yeh %1\$s ko browser mein kholega.",
    "delete_all_confirm_body" to "%1\$d chats hamesha ke liye delete karein? Yeh wapas nahi aayengi.",
    "context_omitted_count" to "%1\$d purane messages chhode gaye",
    "rate_limit_cooldown" to "Cooldown chalu hai — %1\$d s baad try karo",
    "backup_preview_summary" to "Backup verify hua: %1\$d chats, %2\$d messages",
    "auto_switched_reason" to "%1\$s par switch kiya · %2\$s",
    "last_sync_label" to "Last sync: %1\$s",
    "version_line" to "Version %1\$s (%2\$d)"
)

val LocalAppStrings = staticCompositionLocalOf { AppStrings.forLanguage(AppLanguage.EN) }
val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.EN }
