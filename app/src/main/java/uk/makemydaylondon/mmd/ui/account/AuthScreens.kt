package uk.makemydaylondon.mmd.ui.account

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.Icon
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import uk.makemydaylondon.mmd.R
import uk.makemydaylondon.mmd.ui.CodePurpose
import uk.makemydaylondon.mmd.ui.common.ErrorText
import uk.makemydaylondon.mmd.ui.common.CODE_LENGTH
import uk.makemydaylondon.mmd.ui.common.CodeField
import uk.makemydaylondon.mmd.ui.common.FormField
import uk.makemydaylondon.mmd.ui.common.GeneralError
import uk.makemydaylondon.mmd.ui.common.MIN_PASSWORD_LENGTH
import uk.makemydaylondon.mmd.ui.common.MmdScaffold
import uk.makemydaylondon.mmd.ui.common.PasswordField
import uk.makemydaylondon.mmd.ui.common.ReadableColumn
import uk.makemydaylondon.mmd.ui.common.SubmitButton

/** Where the login form can lead */
class LoginActions(
    val onLoggedIn: () -> Unit,
    /** After Google or Apple sign-in created the account */
    val onNewAccount: () -> Unit,
    val onNeedsVerification: (email: String) -> Unit,
    val onForgotPassword: (email: String) -> Unit,
    val onRegister: () -> Unit,
)

/** The login form, pushed when something needs an account (e.g. saving an event). */
@Composable
fun LoginScreen(onBack: () -> Unit, actions: LoginActions) {
    MmdScaffold(stringResource(R.string.login_title), onBack = onBack) { modifier ->
        ReadableColumn(modifier) { LoginForm(actions) }
    }
}

/** Email and password login, and the ways to create an account or reset a password. */
@Composable
fun ColumnScope.LoginForm(actions: LoginActions, viewModel: LoginViewModel = hiltViewModel()) {
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val outcome by viewModel.outcome.collectAsStateWithLifecycle()
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    val canSubmit = email.isNotBlank() && password.isNotEmpty()

    LaunchedEffect(outcome) {
        when (val o = outcome) {
            LoginOutcome.LoggedIn -> actions.onLoggedIn()
            LoginOutcome.NewAccount -> actions.onNewAccount()
            is LoginOutcome.NeedsVerification -> actions.onNeedsVerification(o.email)
            null -> return@LaunchedEffect
        }
        password = ""
        viewModel.consumeOutcome()
    }

    Text(stringResource(R.string.login_intro), color = MaterialTheme.colorScheme.onSurfaceVariant)
    GoogleButton(busy = busy, onToken = viewModel::signInWithGoogle, onPickerOpened = viewModel::clearError)
    AppleButton(busy = busy, onToken = viewModel::signInWithApple, onPageOpened = viewModel::clearError)
    PasskeyLoginButton(busy = busy, viewModel = viewModel)
    Text(
        stringResource(R.string.login_or_email),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.align(Alignment.CenterHorizontally),
    )
    FormField(
        value = email,
        onValueChange = { email = it },
        label = stringResource(R.string.field_email),
        error = error,
        field = "email",
        keyboardType = KeyboardType.Email,
        contentType = ContentType.EmailAddress + ContentType.Username,
    )
    PasswordField(
        value = password,
        onValueChange = { password = it },
        error = error,
        onDone = { viewModel.logIn(email, password) },
    )
    GeneralError(error, shownFields = listOf("email", "password"))
    SubmitButton(stringResource(R.string.action_log_in), busy, canSubmit, onClick = { viewModel.logIn(email, password) })
    TextButton(onClick = { actions.onForgotPassword(email.trim()) }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.action_forgot_password))
    }
    HorizontalDivider()
    OutlinedButton(onClick = actions.onRegister, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.action_create_account))
    }
}

/** "Continue with Google": opens Google's account picker, then hands the token to [onToken]. */
@Composable
private fun GoogleButton(busy: Boolean, onToken: (GoogleCredential.Token) -> Unit, onPickerOpened: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf(false) }
    var problem by rememberSaveable { mutableStateOf<Int?>(null) }

    OutlinedButton(
        onClick = {
            problem = null
            onPickerOpened()
            picking = true
            scope.launch {
                when (val result = GoogleSignIn.request(context)) {
                    is GoogleCredential.Token -> onToken(result)
                    GoogleCredential.Cancelled -> Unit
                    GoogleCredential.NoAccount -> problem = R.string.google_no_account
                    GoogleCredential.Failed -> problem = R.string.google_failed
                }
                picking = false
            }
        },
        enabled = !busy && !picking,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(painterResource(R.drawable.ic_google), contentDescription = null, tint = Color.Unspecified, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.action_continue_with_google))
    }
    problem?.let { ErrorText(stringResource(it)) }
}

/**
 * "Continue with Apple": opens Apple's page in a browser tab. The result
 * comes back through [AppleSignIn.results] when the app reopens.
 */
@Composable
private fun AppleButton(busy: Boolean, onToken: (AppleResult.Token) -> Unit, onPageOpened: () -> Unit) {
    val context = LocalContext.current
    val result by AppleSignIn.results.collectAsStateWithLifecycle()
    var failed by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(result) {
        when (val r = result ?: return@LaunchedEffect) {
            is AppleResult.Token -> onToken(r)
            AppleResult.Cancelled -> Unit
            AppleResult.Failed -> failed = true
        }
        AppleSignIn.consume()
    }

    OutlinedButton(
        onClick = {
            failed = false
            onPageOpened()
            AppleSignIn.start(context)
        },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(painterResource(R.drawable.ic_apple), contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.action_continue_with_apple))
    }
    if (failed) ErrorText(stringResource(R.string.apple_failed))
}

/** "Log in with a passkey": gets a challenge, shows the passkey sheet, then logs in with the result. */
@Composable
private fun PasskeyLoginButton(busy: Boolean, viewModel: LoginViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var problem by rememberSaveable { mutableStateOf<Int?>(null) }

    OutlinedButton(
        onClick = {
            problem = null
            working = true
            scope.launch {
                viewModel.passkeyChallenge()?.let { challenge ->
                    when (val result = PasskeyCredentials.logIn(context, challenge.options)) {
                        is PasskeyResult.Success -> viewModel.logInWithPasskey(challenge, result.json)
                        PasskeyResult.NoPasskey -> problem = R.string.passkey_none
                        PasskeyResult.Cancelled -> Unit
                        else -> problem = R.string.passkey_failed
                    }
                }
                working = false
            }
        },
        enabled = !busy && !working,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.action_log_in_with_passkey))
    }
    problem?.let { ErrorText(stringResource(it)) }
}

@Composable
fun RegisterScreen(onBack: () -> Unit, onCodeSent: (email: String) -> Unit, viewModel: RegisterViewModel = hiltViewModel()) {
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val outcome by viewModel.outcome.collectAsStateWithLifecycle()
    var firstName by rememberSaveable { mutableStateOf("") }
    var lastName by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    val canSubmit = firstName.isNotBlank() && email.isNotBlank() && password.length >= MIN_PASSWORD_LENGTH
    val submit = { viewModel.register(firstName, lastName, email, password) }

    LaunchedEffect(outcome) {
        outcome?.let {
            onCodeSent(it)
            viewModel.consumeOutcome()
        }
    }

    MmdScaffold(stringResource(R.string.register_title), onBack = onBack) { modifier ->
        ReadableColumn(modifier) {
            FormField(firstName, { firstName = it }, stringResource(R.string.field_first_name), error, "first_name", contentType = ContentType.PersonFirstName)
            FormField(lastName, { lastName = it }, stringResource(R.string.field_last_name_optional), error, "last_name", contentType = ContentType.PersonLastName)
            FormField(
                email, { email = it }, stringResource(R.string.field_email), error, "email",
                keyboardType = KeyboardType.Email, contentType = ContentType.EmailAddress,
            )
            PasswordField(password, { password = it }, error, isNew = true, help = stringResource(R.string.register_password_help), onDone = submit)
            GeneralError(error, shownFields = RegisterViewModel.FIELDS)
            SubmitButton(stringResource(R.string.action_create_account), busy, canSubmit, onClick = submit)
        }
    }
}

@Composable
fun ForgotPasswordScreen(
    initialEmail: String,
    onBack: () -> Unit,
    onCodeSent: (email: String) -> Unit,
    viewModel: ForgotPasswordViewModel = hiltViewModel(),
) {
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val outcome by viewModel.outcome.collectAsStateWithLifecycle()
    var email by rememberSaveable { mutableStateOf(initialEmail) }

    LaunchedEffect(outcome) {
        outcome?.let {
            onCodeSent(it)
            viewModel.consumeOutcome()
        }
    }

    MmdScaffold(stringResource(R.string.forgot_password_title), onBack = onBack) { modifier ->
        ReadableColumn(modifier) {
            FormField(
                email, { email = it }, stringResource(R.string.field_email), error, "email",
                keyboardType = KeyboardType.Email, imeAction = ImeAction.Done, onDone = { viewModel.sendCode(email) },
                contentType = ContentType.EmailAddress + ContentType.Username,
                help = stringResource(R.string.forgot_password_help),
            )
            GeneralError(error, shownFields = listOf("email"))
            SubmitButton(stringResource(R.string.action_send_code), busy, email.isNotBlank(), onClick = { viewModel.sendCode(email) })
        }
    }
}

/** Entering an emailed code: confirming an address (which logs in), or setting a new password. */
@Composable
fun EmailCodeScreen(
    onBack: () -> Unit,
    onLoggedIn: () -> Unit,
    onPasswordReset: () -> Unit,
    viewModel: CodeViewModel = hiltViewModel(),
) {
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val outcome by viewModel.outcome.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    var code by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    val verifying = viewModel.purpose == CodePurpose.VerifyEmail

    LaunchedEffect(outcome) {
        if (outcome == CodeOutcome.LoggedIn) {
            viewModel.consumeOutcome()
            onLoggedIn()
        }
    }

    MmdScaffold(
        stringResource(if (verifying) R.string.verify_email_title else R.string.reset_password_title),
        onBack = onBack,
    ) { modifier ->
        ReadableColumn(modifier) {
            Text(stringResource(R.string.code_sent_to, viewModel.email), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(if (verifying) R.string.code_help_verify else R.string.code_help_reset),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CodeField(code, onCodeChange = { new ->
                code = new
                // Confirming an address needs nothing else, so go as soon as the code is complete
                if (verifying && new.length == CODE_LENGTH) viewModel.submit(new, "")
            }, error = error)
            if (!verifying) {
                PasswordField(
                    password, { password = it }, error,
                    label = stringResource(R.string.field_new_password), isNew = true,
                    onDone = { viewModel.submit(code, password) },
                )
            }
            GeneralError(error, shownFields = listOf("code", "password"))
            SubmitButton(
                stringResource(if (verifying) R.string.action_confirm else R.string.action_set_new_password),
                busy, viewModel.canSubmit(code, password),
                onClick = { viewModel.submit(code, password) },
            )
            TextButton(onClick = {
                code = ""
                viewModel.resend()
            }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_send_new_code))
            }
            notice?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }

    (outcome as? CodeOutcome.PasswordChanged)?.let { changed ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.password_changed_title)) },
            text = { Text(changed.message) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.consumeOutcome()
                    onPasswordReset()
                }) { Text(stringResource(R.string.action_log_in)) }
            },
        )
    }
}

/** Changing the password while logged in. The server logs out the account's other devices. */
@Composable
fun ChangePasswordScreen(
    email: String,
    onBack: () -> Unit,
    viewModel: ChangePasswordViewModel = hiltViewModel(),
) {
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val outcome by viewModel.outcome.collectAsStateWithLifecycle()
    var current by rememberSaveable { mutableStateOf("") }
    var new by rememberSaveable { mutableStateOf("") }
    val submit = { viewModel.change(current, new) }

    MmdScaffold(stringResource(R.string.change_password_title), onBack = onBack) { modifier ->
        ReadableColumn(modifier) {
            Text(email, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PasswordField(
                current, { current = it }, error,
                label = stringResource(R.string.field_current_password), field = "current_password",
            )
            PasswordField(
                new, { new = it }, error,
                label = stringResource(R.string.field_new_password), isNew = true,
                help = stringResource(R.string.change_password_help), onDone = submit,
            )
            GeneralError(error, shownFields = listOf("current_password", "password"))
            SubmitButton(stringResource(R.string.change_password_title), busy, viewModel.canSubmit(current, new), onClick = submit)
        }
    }

    outcome?.let { message ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.password_changed_title)) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.consumeOutcome()
                    onBack()
                }) { Text(stringResource(R.string.action_ok)) }
            },
        )
    }
}

