package app.parchment.components.onboarding

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.profile.AvatarPicker
import app.parchment.components.profile.encodeAvatar
import app.parchment.lib.i18n.t
import app.parchment.lib.identity.Handle
import app.parchment.lib.onboarding.OnboardingProfile
import app.parchment.lib.profile.SourceRect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Availability { Checking, Available, Taken }

/** `ProfileSetupStep.vue`: photo, names and username, saved on Continue. */
@Composable
fun ProfileSetupStep() {
    val container = LocalAppContainer.current
    val auth = container.authStore
    val identityStore = container.identityStore
    val me by auth.me.collectAsStateWithLifecycle()
    val identity by identityStore.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var firstName by rememberSaveable { mutableStateOf(me?.firstName.orEmpty()) }
    var lastName by rememberSaveable { mutableStateOf(me?.lastName.orEmpty()) }
    val saved = identity.alias ?: me?.alias.orEmpty()
    var alias by rememberSaveable { mutableStateOf(saved.ifEmpty { OnboardingProfile.autoAlias(firstName, lastName) }) }
    var aliasEdited by rememberSaveable { mutableStateOf(saved.isNotEmpty()) }
    var availability by remember { mutableStateOf<Availability?>(null) }
    var firstNameMissing by remember { mutableStateOf(false) }
    var aliasError by remember { mutableStateOf<String?>(null) }
    var photoBusy by remember { mutableStateOf(false) }
    var photoError by remember { mutableStateOf(false) }

    val validationError = t("onboarding.alias.validationError")
    val takenError = t("onboarding.alias.aliasTaken")
    val saveFailed = t("onboarding.alias.saveFailed")

    LaunchedEffect(firstName, lastName) { if (!aliasEdited) alias = OnboardingProfile.autoAlias(firstName, lastName) }
    LaunchedEffect(alias) {
        aliasError = null
        availability = null
        if (!Handle.isValidAlias(alias)) return@LaunchedEffect
        availability = Availability.Checking
        delay(300)
        availability = try {
            if (alias == identity.alias || identityStore.isAliasAvailable(alias)) Availability.Available else Availability.Taken
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (availability == Availability.Taken) aliasError = takenError
    }

    suspend fun save(): Boolean {
        val first = firstName.trim()
        if (first.isEmpty()) return false.also { firstNameMissing = true }
        if (!Handle.isValidAlias(alias)) return false.also { aliasError = validationError }
        if (availability == Availability.Taken) return false.also { aliasError = takenError }
        val picture = OnboardingProfile.placeholderAvatar(alias).takeIf { me?.picture == null }
        try {
            container.userService.updateMyProfile(first, lastName.trim().ifEmpty { null }, picture)
            auth.updateMe { it.copy(firstName = first, lastName = lastName.trim().ifEmpty { null }, picture = picture ?: it.picture) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        }
        if (alias == identity.alias) return true
        return try {
            identityStore.updateAlias(alias)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            aliasError = saveFailed
            false
        }
    }

    val upload = { image: Bitmap, rect: SourceRect ->
        photoBusy = true
        scope.launch {
            try {
                val picture = container.userService.uploadAvatar(encodeAvatar(image, rect))
                auth.updateMe { it.copy(picture = picture) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                photoError = true
            }
            photoBusy = false
        }
        Unit
    }

    OnboardingPage(actions = { OnboardingContinue(validate = ::save) }) {
        OnboardingHeader(t("onboarding.profile.title"), t("onboarding.profile.description"), art = {
            AvatarPicker(
                me?.picture, me?.initials, photoBusy,
                onUpload = upload,
                onRemove = {
                    photoBusy = true
                    scope.launch {
                        runCatching { container.userService.deleteAvatar() }.onSuccess { auth.updateMe { it.copy(picture = null) } }
                        photoBusy = false
                    }
                },
                onUnreadable = { photoError = true },
                size = 88.dp,
            )
        })
        if (photoError) Text(t("profilePhoto.saveFailed"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = firstName,
                onValueChange = { firstName = it; firstNameMissing = false },
                label = { Text(t("onboarding.profile.firstName")) },
                placeholder = { Text(t("onboarding.profile.firstNamePlaceholder")) },
                isError = firstNameMissing,
                supportingText = if (firstNameMissing) ({ Text(t("onboarding.profile.firstName")) }) else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = lastName,
                onValueChange = { lastName = it },
                label = { Text(t("onboarding.profile.lastName")) },
                placeholder = { Text(t("onboarding.profile.lastNamePlaceholder")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = alias,
                onValueChange = { alias = it; aliasEdited = true },
                label = { Text(t("onboarding.alias.label")) },
                placeholder = { Text(t("onboarding.alias.placeholder")) },
                prefix = { Text("@") },
                trailingIcon = { AliasStatus(availability) },
                isError = aliasError != null,
                supportingText = { Text(aliasError ?: t("onboarding.alias.hint")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun AliasStatus(availability: Availability?) {
    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        when (availability) {
            Availability.Checking -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Availability.Available -> Icon(painterResource(R.drawable.ic_check_circle), contentDescription = null, tint = Color(0xFF2E7D32))
            Availability.Taken -> Icon(painterResource(R.drawable.ic_error), contentDescription = null, tint = MaterialTheme.colorScheme.error)
            null -> {}
        }
    }
}
