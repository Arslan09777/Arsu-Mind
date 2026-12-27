package app.arsumind.android.feature.welcome

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.arsumind.android.app.AppContainer
import app.arsumind.android.core.design.AppLanguage
import app.arsumind.android.core.design.ArsuMark
import app.arsumind.android.core.design.ArsuPrimaryButton
import app.arsumind.android.core.design.ArsuSecondaryButton
import app.arsumind.android.core.design.ArsuSpacing
import app.arsumind.android.core.design.ArsuTheme
import app.arsumind.android.core.design.ArsuType
import app.arsumind.android.core.design.ArsuWordmark
import app.arsumind.android.core.design.ProviderAvatar
import app.arsumind.android.core.security.HostValidationResult
import app.arsumind.android.core.security.HostValidator
import app.arsumind.android.domain.ConsentScope
import app.arsumind.android.domain.CredentialStatus
import app.arsumind.android.domain.ProviderType
import app.arsumind.android.providers.AuthTestResult
import kotlinx.coroutines.launch

@Composable
fun LanguageSelectorScreen(
    initialSelection: AppLanguage?,
    onSelectLanguage: (AppLanguage) -> Unit,
    onContinue: (AppLanguage) -> Unit
) {
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    var selected by remember { mutableStateOf(initialSelection) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = ArsuSpacing.horizontalMargin, vertical = ArsuSpacing.sectionGap),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Spacer(Modifier.height(16.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ArsuMark(size = 56.dp, knockoutColor = colors.canvas)
            Spacer(Modifier.height(20.dp))
            Text(
                text = s.langHeading,
                style = ArsuType.screenTitle,
                color = colors.primaryText,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(28.dp))

            LanguageOptionCard(
                title = "English",
                subtitle = "Clean English UI and default replies",
                selected = selected == AppLanguage.EN,
                onClick = {
                    selected = AppLanguage.EN
                    onSelectLanguage(AppLanguage.EN)
                }
            )
            Spacer(Modifier.height(12.dp))
            LanguageOptionCard(
                title = "Hinglish (Roman Hindi)",
                subtitle = "Roman Hindi UI aur default jawab",
                selected = selected == AppLanguage.HINGLISH,
                onClick = {
                    selected = AppLanguage.HINGLISH
                    onSelectLanguage(AppLanguage.HINGLISH)
                }
            )
        }

        ArsuPrimaryButton(
            text = if (selected == AppLanguage.HINGLISH) "Aage badho" else "Continue",
            enabled = selected != null,
            onClick = { selected?.let(onContinue) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun LanguageOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = ArsuTheme.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = if (selected) colors.userBubble else colors.surface,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) colors.cyanFocus else colors.divider
        )
    ) {
        Row(
            modifier = Modifier.padding(ArsuSpacing.cardPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = ArsuType.button.copy(fontSize = 17.sp), color = colors.primaryText)
                Spacer(Modifier.height(4.dp))
                Text(text = subtitle, style = ArsuType.metadata.copy(fontSize = 13.sp), color = colors.secondaryText)
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = title,
                    tint = colors.cyanFocus,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
fun WelcomeScreen(
    onAddApiKey: () -> Unit,
    onExploreOffline: () -> Unit,
    onBack: () -> Unit
) {
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = ArsuSpacing.horizontalMargin, vertical = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = s.back, tint = colors.primaryText)
            }
            Spacer(Modifier.height(20.dp))
            ArsuWordmark(markSize = 44.dp, fontSize = 28.sp, knockoutColor = colors.canvas)
            Spacer(Modifier.height(10.dp))
            Text(
                text = s.tagline,
                style = ArsuType.welcomeHeading,
                color = colors.primaryText
            )
            Spacer(Modifier.height(28.dp))

            WelcomeInfoRow(Icons.Rounded.Key, s.welcomePoint1Title, s.welcomePoint1Body)
            Spacer(Modifier.height(16.dp))
            WelcomeInfoRow(Icons.Rounded.Lock, s.welcomePoint2Title, s.welcomePoint2Body)
            Spacer(Modifier.height(16.dp))
            WelcomeInfoRow(Icons.Rounded.Cloud, s.welcomePoint3Title, s.welcomePoint3Body)
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ArsuPrimaryButton(
                text = s.addApiKey,
                onClick = onAddApiKey,
                icon = Icons.Rounded.Key,
                modifier = Modifier.fillMaxWidth()
            )
            ArsuSecondaryButton(
                text = s.exploreOffline,
                onClick = onExploreOffline,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun WelcomeInfoRow(icon: ImageVector, title: String, body: String) {
    val colors = ArsuTheme.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.divider)
    ) {
        Row(
            modifier = Modifier.padding(ArsuSpacing.cardPadding),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(colors.raisedSheet, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = colors.cyanFocus, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = ArsuType.button, color = colors.primaryText)
                Spacer(Modifier.height(4.dp))
                Text(body, style = ArsuType.metadata.copy(fontSize = 13.sp, lineHeight = 19.sp), color = colors.secondaryText)
            }
        }
    }
}

@Composable
fun ProviderSetupWizardScreen(
    container: AppContainer,
    onComplete: () -> Unit,
    onSkipToOffline: () -> Unit,
    onBack: () -> Unit
) {
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedType by remember { mutableStateOf(ProviderType.OPENROUTER) }
    var customBaseUrl by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var nickname by remember { mutableStateOf("") }
    var revealKey by remember { mutableStateOf(false) }

    var allowInAuto by remember { mutableStateOf(false) }
    var allowText by remember { mutableStateOf(true) }
    var allowContext by remember { mutableStateOf(true) }
    var allowImages by remember { mutableStateOf(false) }

    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<AuthTestResult?>(null) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var savedProviderId by remember { mutableStateOf<String?>(null) }
    var savedCredId by remember { mutableStateOf<String?>(null) }

    val effectiveUrl = if (selectedType.isCustom) customBaseUrl else selectedType.defaultBaseUrl
    val domainPreview = remember(effectiveUrl) {
        if (effectiveUrl.isBlank()) "" else HostValidator.extractHostOrFallback(effectiveUrl)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ArsuSpacing.horizontalMargin, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = s.back, tint = colors.primaryText)
            }
            TextButton(onClick = onSkipToOffline) {
                Text(s.skip, style = ArsuType.button, color = colors.secondaryText)
            }
        }

        Text(s.setupProviderTitle, style = ArsuType.screenTitle, color = colors.primaryText)
        Text(s.setupProviderSubtitle, style = ArsuType.metadata.copy(fontSize = 14.sp), color = colors.secondaryText)

        // Provider grid
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ProviderType.realProviders.chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { p ->
                        val isSel = p == selectedType
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    selectedType = p
                                    testResult = null
                                    validationError = null
                                },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSel) colors.userBubble else colors.surface,
                            border = BorderStroke(if (isSel) 2.dp else 1.dp, if (isSel) colors.cyanFocus else colors.divider)
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ProviderAvatar(p.initials, modifier = Modifier.size(32.dp), accent = if (isSel) colors.cyanFocus else colors.primary)
                                Spacer(Modifier.width(8.dp))
                                Text(p.displayName, style = ArsuType.metadata.copy(fontWeight = FontWeight.SemiBold), color = colors.primaryText)
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        if (selectedType.officialKeyUrl.isNotBlank()) {
            ArsuSecondaryButton(
                text = s.openKeyPage,
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(selectedType.officialKeyUrl)))
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (selectedType.isCustom) {
            OutlinedTextField(
                value = customBaseUrl,
                onValueChange = {
                    customBaseUrl = it
                    validationError = null
                },
                label = { Text(s.customBaseUrlLabel) },
                placeholder = { Text("https://api.example.com/v1") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.cyanFocus,
                    unfocusedBorderColor = colors.divider,
                    focusedTextColor = colors.primaryText,
                    unfocusedTextColor = colors.primaryText
                )
            )
            if (domainPreview.isNotBlank()) {
                Text("${s.customDomainPreview}: $domainPreview", style = ArsuType.metadata, color = colors.cyanFocus)
            }
        }

        OutlinedTextField(
            value = apiKey,
            onValueChange = {
                apiKey = it
                validationError = null
                testResult = null
            },
            label = { Text(s.keyFieldLabel) },
            singleLine = true,
            visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
                IconButton(onClick = { revealKey = !revealKey }) {
                    Icon(
                        imageVector = if (revealKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = null,
                        tint = colors.secondaryText
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.cyanFocus,
                unfocusedBorderColor = colors.divider,
                focusedTextColor = colors.primaryText,
                unfocusedTextColor = colors.primaryText
            )
        )

        OutlinedTextField(
            value = nickname,
            onValueChange = { nickname = it },
            label = { Text(s.keyNicknameLabel) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.cyanFocus,
                unfocusedBorderColor = colors.divider,
                focusedTextColor = colors.primaryText,
                unfocusedTextColor = colors.primaryText
            )
        )

        // Provider-specific honest notice
        val disclosure = when (selectedType) {
            ProviderType.OPENROUTER -> s.openRouterDisclosure
            ProviderType.NVIDIA_NIM -> s.nvidiaTrialNote
            ProviderType.DEEPSEEK -> s.deepSeekNote
            ProviderType.GEMINI -> s.geminiTierNote
            else -> null
        }
        if (disclosure != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.divider)
            ) {
                Text(
                    text = disclosure,
                    style = ArsuType.metadata,
                    color = colors.secondaryText,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // Strict Free info & Test Connection
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.divider)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s.consentTitle, style = ArsuType.button, color = colors.primaryText)
                ConsentRow(s.consentAutoAllow, allowInAuto) { allowInAuto = it }
                ConsentRow(s.consentText, allowText) { allowText = it }
                ConsentRow(s.consentContext, allowContext) { allowContext = it }
                ConsentRow(s.consentImages, allowImages) { allowImages = it }
            }
        }

        if (validationError != null) {
            Surface(shape = RoundedCornerShape(12.dp), color = colors.errorBlocked.copy(alpha = 0.14f)) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = colors.errorBlocked)
                    Spacer(Modifier.width(8.dp))
                    Text(validationError!!, style = ArsuType.metadata, color = colors.errorBlocked)
                }
            }
        }

        testResult?.let { res ->
            val ok = res.status == CredentialStatus.KEY_ACCEPTED || res.status == CredentialStatus.GENERATION_VERIFIED
            val tint = if (ok) colors.freeSuccess else if (res.status == CredentialStatus.LIST_LOADED_KEY_UNVERIFIED) colors.limitedWarning else colors.errorBlocked
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = tint.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, tint.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val headline = when (res.status) {
                        CredentialStatus.KEY_ACCEPTED -> "${s.testKeyAccepted} · ${s.testModelsListed} (${res.models.size})"
                        CredentialStatus.LIST_LOADED_KEY_UNVERIFIED -> "${s.testListLoadedUnverified} (${res.models.size})"
                        CredentialStatus.GENERATION_VERIFIED -> s.testGenVerified
                        CredentialStatus.REJECTED -> s.keyRejected
                        CredentialStatus.ACCESS_DENIED -> s.accessDenied
                        else -> res.error?.safeMessage ?: s.offlineError
                    }
                    Text(headline, style = ArsuType.button, color = tint)
                    if (res.note.isNotBlank()) {
                        Text(res.note, style = ArsuType.metadata, color = colors.primaryText)
                    }
                    Text(s.testGenSkipped, style = ArsuType.metadata, color = colors.secondaryText)
                }
            }
        }

        ArsuSecondaryButton(
            text = if (testing) s.stateChecking else s.testConnection,
            enabled = !testing && apiKey.isNotBlank(),
            onClick = {
                val repo = container.repository ?: return@ArsuSecondaryButton
                if (selectedType.isCustom) {
                    val check = HostValidator.validateHttpsBaseUrl(customBaseUrl)
                    if (check is HostValidationResult.Invalid) {
                        validationError = check.reason
                        return@ArsuSecondaryButton
                    }
                }
                testing = true
                validationError = null
                scope.launch {
                    val (prov, cred) = repo.saveProviderAndKey(
                        type = selectedType,
                        displayName = selectedType.displayName,
                        baseUrl = effectiveUrl,
                        apiKey = apiKey,
                        alias = nickname,
                        consent = ConsentScope(allowInAuto, allowText, allowContext, allowImages),
                        existingProviderId = savedProviderId,
                        existingCredentialId = savedCredId
                    )
                    savedProviderId = prov.id
                    savedCredId = cred.id
                    testResult = repo.testAndSyncModels(cred.id)
                    testing = false
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        if (testing) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.cyanFocus, modifier = Modifier.size(28.dp))
            }
        }

        ArsuPrimaryButton(
            text = s.startChat,
            enabled = !testing && (savedCredId != null || apiKey.isNotBlank()),
            onClick = {
                val repo = container.repository ?: return@ArsuPrimaryButton
                scope.launch {
                    if (savedCredId == null && apiKey.isNotBlank()) {
                        if (selectedType.isCustom) {
                            val check = HostValidator.validateHttpsBaseUrl(customBaseUrl)
                            if (check is HostValidationResult.Invalid) {
                                validationError = check.reason
                                return@launch
                            }
                        }
                        repo.saveProviderAndKey(
                            type = selectedType,
                            displayName = selectedType.displayName,
                            baseUrl = effectiveUrl,
                            apiKey = apiKey,
                            alias = nickname,
                            consent = ConsentScope(allowInAuto, allowText, allowContext, allowImages)
                        )
                    } else if (savedProviderId != null) {
                        repo.updateProviderConsent(
                            savedProviderId!!,
                            ConsentScope(allowInAuto, allowText, allowContext, allowImages)
                        )
                    }
                    onComplete()
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ConsentRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = ArsuTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onChange,
            colors = CheckboxDefaults.colors(
                checkedColor = colors.cyanFocus,
                checkmarkColor = colors.canvas,
                uncheckedColor = colors.secondaryText
            )
        )
        Spacer(Modifier.width(4.dp))
        Text(label, style = ArsuType.metadata.copy(fontSize = 13.sp), color = colors.primaryText)
    }
}
