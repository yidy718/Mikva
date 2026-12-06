package dev.yidy.mikva.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.yidy.mikva.data.auth.AuthSession
import dev.yidy.mikva.data.format.PlaceFormatter
import dev.yidy.mikva.data.submit.SubmittedPlace

enum class AuthMode {
    SIGN_IN,
    SIGN_UP,
    FORGOT_PASSWORD,
}

enum class AuthContinueReason {
    NONE,
    ADD_PLACE,
    UPDATE_HOURS,
    UPDATE_MINYANIM,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    session: AuthSession?,
    authMode: AuthMode,
    authBusy: Boolean,
    authError: String?,
    authNotice: String?,
    continueReason: AuthContinueReason,
    myPlaces: List<SubmittedPlace>,
    myPlacesLoading: Boolean,
    myPlacesError: String?,
    isHebrew: Boolean,
    onBack: () -> Unit,
    onChangeAuthMode: (AuthMode) -> Unit,
    onSignIn: (email: String, password: String) -> Unit,
    onSignUp: (email: String, password: String) -> Unit,
    onResetPassword: (email: String) -> Unit,
    onSignOut: () -> Unit,
    onAddPlace: () -> Unit,
    onRefreshMyPlaces: () -> Unit,
    onOpenApprovedPlace: (SubmittedPlace) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isHebrew) "חשבון" else "Account",
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (isHebrew) "חזרה" else "Back",
                        )
                    }
                },
                actions = {
                    if (session != null) {
                        IconButton(onClick = onRefreshMyPlaces, enabled = !myPlacesLoading) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = if (isHebrew) "רענון" else "Refresh",
                            )
                        }
                    }
                },
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (session == null) {
                SignedOutContent(
                    authMode = authMode,
                    authBusy = authBusy,
                    authError = authError,
                    authNotice = authNotice,
                    continueReason = continueReason,
                    isHebrew = isHebrew,
                    onChangeAuthMode = onChangeAuthMode,
                    onSignIn = onSignIn,
                    onSignUp = onSignUp,
                    onResetPassword = onResetPassword,
                )
            } else {
                SignedInContent(
                    session = session,
                    authBusy = authBusy,
                    myPlaces = myPlaces,
                    myPlacesLoading = myPlacesLoading,
                    myPlacesError = myPlacesError,
                    isHebrew = isHebrew,
                    onSignOut = onSignOut,
                    onAddPlace = onAddPlace,
                    onRefreshMyPlaces = onRefreshMyPlaces,
                    onOpenApprovedPlace = onOpenApprovedPlace,
                )
            }
        }
    }
}

@Composable
private fun SignedOutContent(
    authMode: AuthMode,
    authBusy: Boolean,
    authError: String?,
    authNotice: String?,
    continueReason: AuthContinueReason,
    isHebrew: Boolean,
    onChangeAuthMode: (AuthMode) -> Unit,
    onSignIn: (String, String) -> Unit,
    onSignUp: (String, String) -> Unit,
    onResetPassword: (String) -> Unit,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }

    if (continueReason != AuthContinueReason.NONE) {
        val reasonText = when (continueReason) {
            AuthContinueReason.ADD_PLACE ->
                if (isHebrew) "יש להתחבר כדי להוסיף מקום." else "Sign in to add a place."
            AuthContinueReason.UPDATE_HOURS ->
                if (isHebrew) "יש להתחבר כדי לעדכן שעות פעילות." else "Sign in to update opening hours."
            AuthContinueReason.UPDATE_MINYANIM ->
                if (isHebrew) "יש להתחבר כדי לעדכן זמני מניינים." else "Sign in to update minyan times."
            AuthContinueReason.NONE -> ""
        }
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = reasonText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(14.dp),
            )
        }
    }

    if (!authNotice.isNullOrBlank()) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = authNotice,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(14.dp),
            )
        }
    }

    if (!authError.isNullOrBlank()) {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = authError,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(14.dp),
            )
        }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = when (authMode) {
                    AuthMode.SIGN_IN -> if (isHebrew) "התחברות" else "Sign in"
                    AuthMode.SIGN_UP -> if (isHebrew) "יצירת חשבון" else "Create account"
                    AuthMode.FORGOT_PASSWORD -> if (isHebrew) "איפוס סיסמה" else "Reset password"
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            Text(
                text = when (authMode) {
                    AuthMode.SIGN_IN -> if (isHebrew) {
                        "התחברו עם חשבון mikva.yidy.dev שלכם."
                    } else {
                        "Sign in with your mikva.yidy.dev account."
                    }
                    AuthMode.SIGN_UP -> if (isHebrew) {
                        "צרו חשבון כדי להוסיף מקומות ולעקוב אחריהם."
                    } else {
                        "Create an account to add places and track their status."
                    }
                    AuthMode.FORGOT_PASSWORD -> if (isHebrew) {
                        "הזינו את כתובת האימייל ונשלח לכם קישור להגדרת סיסמה חדשה."
                    } else {
                        "Enter your email and we'll send you a link to set a new password."
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text(if (isHebrew) "אימייל" else "Email") },
                singleLine = true,
                enabled = !authBusy,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = if (authMode == AuthMode.FORGOT_PASSWORD) ImeAction.Done else ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (authMode == AuthMode.FORGOT_PASSWORD && !authBusy) {
                            onResetPassword(email)
                        }
                    }
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            if (authMode != AuthMode.FORGOT_PASSWORD) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(if (isHebrew) "סיסמה" else "Password") },
                    supportingText = if (authMode == AuthMode.SIGN_UP) {
                        { Text(if (isHebrew) "לפחות 6 תווים" else "At least 6 characters") }
                    } else null,
                    singleLine = true,
                    enabled = !authBusy,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (passwordVisible) {
                                    if (isHebrew) "הסתר סיסמה" else "Hide password"
                                } else {
                                    if (isHebrew) "הצג סיסמה" else "Show password"
                                },
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (!authBusy) {
                                when (authMode) {
                                    AuthMode.SIGN_IN -> onSignIn(email, password)
                                    AuthMode.SIGN_UP -> onSignUp(email, password)
                                    AuthMode.FORGOT_PASSWORD -> Unit
                                }
                            }
                        }
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Button(
                onClick = {
                    when (authMode) {
                        AuthMode.SIGN_IN -> onSignIn(email, password)
                        AuthMode.SIGN_UP -> onSignUp(email, password)
                        AuthMode.FORGOT_PASSWORD -> onResetPassword(email)
                    }
                },
                enabled = !authBusy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (authBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = when (authMode) {
                        AuthMode.SIGN_IN -> if (isHebrew) "התחברות" else "Sign in"
                        AuthMode.SIGN_UP -> if (isHebrew) "יצירת חשבון" else "Create account"
                        AuthMode.FORGOT_PASSWORD -> if (isHebrew) "שלח קישור לאיפוס" else "Send reset link"
                    }
                )
            }

            when (authMode) {
                AuthMode.SIGN_IN -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TextButton(
                            onClick = { onChangeAuthMode(AuthMode.FORGOT_PASSWORD) },
                            enabled = !authBusy,
                        ) {
                            Text(if (isHebrew) "שכחתי סיסמה" else "Forgot password?")
                        }
                        TextButton(
                            onClick = { onChangeAuthMode(AuthMode.SIGN_UP) },
                            enabled = !authBusy,
                        ) {
                            Text(if (isHebrew) "יצירת חשבון" else "Create account")
                        }
                    }
                }
                AuthMode.SIGN_UP -> {
                    TextButton(
                        onClick = { onChangeAuthMode(AuthMode.SIGN_IN) },
                        enabled = !authBusy,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Text(if (isHebrew) "כבר יש חשבון? התחברות" else "Already have an account? Sign in")
                    }
                }
                AuthMode.FORGOT_PASSWORD -> {
                    TextButton(
                        onClick = { onChangeAuthMode(AuthMode.SIGN_IN) },
                        enabled = !authBusy,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Text(if (isHebrew) "חזרה להתחברות" else "Back to sign in")
                    }
                }
            }
        }
    }
}

@Composable
private fun SignedInContent(
    session: AuthSession,
    authBusy: Boolean,
    myPlaces: List<SubmittedPlace>,
    myPlacesLoading: Boolean,
    myPlacesError: String?,
    isHebrew: Boolean,
    onSignOut: () -> Unit,
    onAddPlace: () -> Unit,
    onRefreshMyPlaces: () -> Unit,
    onOpenApprovedPlace: (SubmittedPlace) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.AccountCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isHebrew) "מחובר/ת" else "Signed in",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = session.email,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onAddPlace,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isHebrew) "הוספת מקום" else "Add a place")
                }
                OutlinedButton(
                    onClick = onSignOut,
                    enabled = !authBusy,
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isHebrew) "התנתקות" else "Sign out")
                }
            }
        }
    }

    Text(
        text = if (isHebrew) "המקומות שלי" else "My places",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
    )

    when {
        myPlacesLoading && myPlaces.isEmpty() -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
        myPlacesError != null && myPlaces.isEmpty() -> {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = myPlacesError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedButton(onClick = onRefreshMyPlaces) {
                        Text(if (isHebrew) "נסו שוב" else "Try again")
                    }
                }
            }
        }
        myPlaces.isEmpty() -> {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Text(
                    text = if (isHebrew) {
                        "עדיין לא הוספת מקומות. לחצו על \"הוספת מקום\" כדי לשלוח מקום חדש."
                    } else {
                        "You haven't added any places yet. Tap \"Add a place\" to submit one."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        else -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (item in myPlaces) {
                    SubmittedPlaceCard(
                        place = item,
                        isHebrew = isHebrew,
                        onClick = if (item.isApproved) ({ onOpenApprovedPlace(item) }) else null,
                    )
                }
            }
        }
    }

    Spacer(Modifier.height(8.dp))
}

@Composable
private fun SubmittedPlaceCard(
    place: SubmittedPlace,
    isHebrew: Boolean,
    onClick: (() -> Unit)?,
) {
    val cardModifier = if (onClick != null) {
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    } else {
        Modifier.fillMaxWidth()
    }
    Card(
        modifier = cardModifier,
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = place.displayName(isHebrew).ifBlank { place.address ?: place.id },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val catLabel = place.placeCategory?.let { PlaceFormatter.categoryShortLabel(it, isHebrew) }
                val subtitle = listOfNotNull(catLabel, place.address?.takeIf { it.isNotBlank() }).joinToString(" · ")
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                StatusBadge(status = place.status, isHebrew = isHebrew)
            }
            if (onClick != null) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatusBadge(status: String, isHebrew: Boolean) {
    val (bg, fg, label) = when (status) {
        "approved" -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            if (isHebrew) "על המפה" else "On the map",
        )
        "rejected" -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            if (isHebrew) "לא אושר" else "Not approved",
        )
        else -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            if (isHebrew) "ממתין לאישור" else "Waiting for review",
        )
    }
    Surface(
        color = bg,
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}
