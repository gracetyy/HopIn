package hk.hku.hopin.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.shape.RoundedCornerShape
import hk.hku.hopin.ui.components.*
import hk.hku.hopin.ui.theme.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import hk.hku.hopin.R
import hk.hku.hopin.data.AuthRepository
import hk.hku.hopin.data.SamePasswordException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class AuthPage { LOGIN, REGISTER, VERIFY, FORGOT_EMAIL, FORGOT_CODE, RESET_PASSWORD }
private val usernamePattern = Regex("^[a-z][a-z0-9_]{2,19}$")
private const val verificationCodeLength = 8

@Composable
fun AuthScreen(auth: AuthRepository, onLanguage: (String) -> Unit) {
    var page by rememberSaveable { mutableStateOf(AuthPage.LOGIN) }
    var username by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var identifier by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var recoveryEmail by rememberSaveable { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var languageMenu by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val genericError = stringResource(R.string.auth_network_error)
    val resentMessage = stringResource(R.string.auth_resent, email)
    val resetSentMessage = stringResource(R.string.auth_reset_code_sent, recoveryEmail)
    val resetSuccessMessage = stringResource(R.string.auth_reset_success)
    val samePasswordMessage = stringResource(R.string.auth_same_password)

    fun submit(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        notice = null
        scope.launch {
            try { action() }
            catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                error = if (failure is SamePasswordException) samePasswordMessage else failure.message ?: genericError
            }
            finally { busy = false }
        }
    }

    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Box {
                TextButton(onClick = { languageMenu = true }) {
                    Icon(Icons.Rounded.Language, null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.language))
                }
                DropdownMenu(expanded = languageMenu, onDismissRequest = { languageMenu = false }) {
                    listOf("" to R.string.system_language, "en" to R.string.english,
                        "zh-Hant" to R.string.traditional_chinese).forEach { (tag, label) ->
                        DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = {
                            languageMenu = false
                            onLanguage(tag)
                        })
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(shape = RoundedCornerShape(32.dp), color = SoftPurple) { Bunny(Modifier.size(120.dp).padding(8.dp)) }
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall, color = Plum)
            Text(stringResource(R.string.auth_welcome_detail), style = MaterialTheme.typography.bodyMedium, color = MutedPurple)
        }
        Spacer(Modifier.height(4.dp))
        Text(stringResource(when (page) {
            AuthPage.LOGIN -> R.string.auth_login_title
            AuthPage.REGISTER -> R.string.auth_register_title
            AuthPage.VERIFY -> R.string.auth_verify_title
            AuthPage.FORGOT_EMAIL -> R.string.auth_forgot_title
            AuthPage.FORGOT_CODE -> R.string.auth_reset_verify_title
            AuthPage.RESET_PASSWORD -> R.string.auth_reset_password_title
        }), style = MaterialTheme.typography.headlineSmall)

        when (page) {
            AuthPage.LOGIN -> {
                OutlinedTextField(identifier, { identifier = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.auth_identifier)) },
                    leadingIcon = { Icon(Icons.Rounded.PersonOutline, null) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                    trailingIcon = { IconButton(onClick = { passwordVisible = !passwordVisible }) { Icon(if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, stringResource(if (passwordVisible) R.string.auth_hide_password else R.string.auth_show_password)) } },
                    label = { Text(stringResource(R.string.auth_password)) })
                Button(onClick = { submit { auth.signIn(identifier, password) } },
                    enabled = !busy && identifier.isNotBlank() && password.isNotBlank(), modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                    Text(stringResource(R.string.auth_login))
                }
                TextButton(onClick = { page = AuthPage.REGISTER; error = null; password = "" }, modifier = Modifier.fillMaxWidth(), enabled = !busy) {
                    Text(stringResource(R.string.auth_create_account))
                }
                TextButton(onClick = {
                    recoveryEmail = identifier.takeIf { '@' in it }.orEmpty()
                    password = ""
                    error = null
                    page = AuthPage.FORGOT_EMAIL
                }, enabled = !busy) { Text(stringResource(R.string.auth_forgot_password)) }
            }
            AuthPage.REGISTER -> {
                OutlinedTextField(username, { username = it.lowercase() }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.auth_username)) },
                    supportingText = { Text(stringResource(R.string.auth_username_hint)) })
                OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.auth_email)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                    trailingIcon = { IconButton(onClick = { passwordVisible = !passwordVisible }) { Icon(if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, stringResource(if (passwordVisible) R.string.auth_hide_password else R.string.auth_show_password)) } },
                    label = { Text(stringResource(R.string.auth_password)) })
                Button(onClick = {
                    submit {
                        auth.signUp(username, email, password)
                        password = ""
                        page = AuthPage.VERIFY
                    }
                }, enabled = !busy && usernamePattern.matches(username.trim()) &&
                    android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() && password.length >= 8,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) { Text(stringResource(R.string.auth_create_account)) }
                TextButton(onClick = { page = AuthPage.LOGIN; error = null; password = "" }) {
                    Text(stringResource(R.string.auth_have_account))
                }
            }
            AuthPage.VERIFY -> {
                Text(stringResource(R.string.auth_code_sent, email))
                OutlinedTextField(code, { code = it.filter(Char::isDigit).take(verificationCodeLength) }, Modifier.fillMaxWidth(),
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = { Text(stringResource(R.string.auth_code)) })
                Button(onClick = { submit { auth.verify(email, code) } }, enabled = !busy && code.length == verificationCodeLength,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) { Text(stringResource(R.string.auth_verify)) }
                TextButton(onClick = {
                    submit { auth.resend(email); notice = resentMessage }
                }, enabled = !busy) { Text(stringResource(R.string.auth_resend)) }
                TextButton(onClick = { page = AuthPage.LOGIN; error = null }) {
                    Text(stringResource(R.string.auth_back_login))
                }
            }
            AuthPage.FORGOT_EMAIL -> {
                Text(stringResource(R.string.auth_forgot_instructions))
                OutlinedTextField(recoveryEmail, { recoveryEmail = it }, Modifier.fillMaxWidth(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    label = { Text(stringResource(R.string.auth_email)) })
                Button(onClick = { submit {
                    auth.sendPasswordReset(recoveryEmail)
                    code = ""
                    page = AuthPage.FORGOT_CODE
                } }, enabled = !busy && android.util.Patterns.EMAIL_ADDRESS.matcher(recoveryEmail.trim()).matches(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) { Text(stringResource(R.string.auth_send_reset_code)) }
                TextButton(onClick = { auth.cancelPasswordReset(); page = AuthPage.LOGIN; error = null }, enabled = !busy) {
                    Text(stringResource(R.string.auth_back_login))
                }
            }
            AuthPage.FORGOT_CODE -> {
                Text(resetSentMessage)
                OutlinedTextField(code, { code = it.filter(Char::isDigit).take(verificationCodeLength) }, Modifier.fillMaxWidth(),
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = { Text(stringResource(R.string.auth_code)) })
                Button(onClick = { submit { auth.verifyRecovery(recoveryEmail, code); page = AuthPage.RESET_PASSWORD } },
                    enabled = !busy && code.length == verificationCodeLength, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                    Text(stringResource(R.string.auth_verify_code))
                }
                TextButton(onClick = { submit { auth.sendPasswordReset(recoveryEmail); code = ""; notice = resetSentMessage } },
                    enabled = !busy) { Text(stringResource(R.string.auth_resend)) }
                TextButton(onClick = { auth.cancelPasswordReset(); page = AuthPage.FORGOT_EMAIL; error = null }, enabled = !busy) {
                    Text(stringResource(R.string.auth_change_email))
                }
            }
            AuthPage.RESET_PASSWORD -> {
                OutlinedTextField(newPassword, { newPassword = it }, Modifier.fillMaxWidth(), singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text(stringResource(R.string.auth_new_password)) })
                OutlinedTextField(confirmPassword, { confirmPassword = it }, Modifier.fillMaxWidth(), singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text(stringResource(R.string.auth_confirm_password)) })
                if (confirmPassword.isNotEmpty() && confirmPassword != newPassword) {
                    Text(stringResource(R.string.auth_passwords_do_not_match), color = MaterialTheme.colorScheme.error)
                }
                Button(onClick = { submit {
                    auth.resetPassword(newPassword)
                    newPassword = ""
                    confirmPassword = ""
                    code = ""
                    password = ""
                    page = AuthPage.LOGIN
                    notice = resetSuccessMessage
                } }, enabled = !busy && newPassword.length >= 8 && newPassword == confirmPassword,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) { Text(stringResource(R.string.auth_reset_password)) }
                TextButton(onClick = { auth.cancelPasswordReset(); page = AuthPage.LOGIN; error = null }, enabled = !busy) {
                    Text(stringResource(R.string.auth_back_login))
                }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        notice?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        error?.let { Notice(it, error = true) }
        if (!auth.configured) Text(stringResource(R.string.auth_not_configured), color = MaterialTheme.colorScheme.error)
    }
}
