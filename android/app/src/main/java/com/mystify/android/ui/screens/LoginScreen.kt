package com.mystify.android.ui.screens

import com.mystify.android.BuildConfig
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mystify.android.domain.model.AuthState
import com.mystify.android.domain.model.DeviceAuthPrompt
import com.mystify.android.domain.model.Skin
import com.mystify.android.ui.components.MystifyBackdrop
import com.mystify.android.ui.components.MystifySurfacePanel
import com.mystify.android.ui.theme.LocalMystifyColors
import com.mystify.android.ui.theme.MystifySpacing

@Composable
fun LoginScreen(
    authState: AuthState,
    selectedSkin: Skin,
    configuredClientId: String,
    devicePrompt: DeviceAuthPrompt?,
    onSelectSkin: (Skin) -> Unit,
    onSaveClientId: (String) -> Unit,
    onSignInPkce: () -> Unit,
    onStartDeviceLogin: (() -> Unit)? = null,
    onContinueOfflineLocal: () -> Unit
) {
    val colors = LocalMystifyColors.current
    var showClientId by remember { mutableStateOf(configuredClientId.isBlank()) }
    var clientIdInput by remember(configuredClientId) { mutableStateOf(configuredClientId) }

    MystifyBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = MystifySpacing.ScreenPadding, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(colors.accent, colors.bgRaised)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.MusicNote,
                    contentDescription = null,
                    tint = colors.inkOnAccent,
                    modifier = Modifier.size(38.dp)
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Mystify",
                    style = MaterialTheme.typography.headlineLarge,
                    color = colors.textPrimary
                )
                Text(
                    text = "Your Spotify library and local music in a fast, native Android app.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Choose your look",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SkinChoiceCard(
                        title = "Liquid Glass",
                        subtitle = "Frosted surfaces over tinted art",
                        selected = selectedSkin == Skin.GLASS,
                        isGlassPreview = true,
                        onClick = { onSelectSkin(Skin.GLASS) },
                        modifier = Modifier.weight(1f)
                    )
                    SkinChoiceCard(
                        title = "Flat Mystify",
                        subtitle = "Classic dark panels & green accent",
                        selected = selectedSkin == Skin.SPOTIFY,
                        isGlassPreview = false,
                        onClick = { onSelectSkin(Skin.SPOTIFY) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            MystifySurfacePanel(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = {
                            if (clientIdInput.isNotBlank() && clientIdInput.trim() != configuredClientId) {
                                onSaveClientId(clientIdInput.trim())
                            }
                            onSignInPkce()
                        },
                        enabled = authState !is AuthState.Loading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.inkOnAccent
                        )
                    ) {
                        if (authState is AuthState.Loading || authState is AuthState.AwaitingCallback) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = colors.inkOnAccent,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.size(10.dp))
                            Text(
                                if (authState is AuthState.AwaitingCallback) "Waiting for browser…" else "Connecting…"
                            )
                        } else {
                            Text("Sign in with Spotify", fontWeight = FontWeight.Bold)
                        }
                    }

                    if (onStartDeviceLogin != null) OutlinedButton(
                        onClick = onStartDeviceLogin,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, colors.borderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary)
                    ) {
                        Text("Use device code instead")
                    }

                    if (devicePrompt != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = colors.bgRaised,
                            border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.5f))
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Open ${devicePrompt.verificationUri} and enter:",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = devicePrompt.userCode,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = colors.accent,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }

                    if (authState is AuthState.Error) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = colors.error.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, colors.error.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = authState.error.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MystifySpacing.MinTouchTarget)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showClientId = !showClientId }
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (configuredClientId.isBlank()) {
                                "Spotify Client ID (required for OAuth)"
                            } else {
                                "Spotify Client ID configured"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = if (configuredClientId.isBlank()) colors.accent else colors.textSecondary
                        )
                        Icon(
                            imageVector = if (showClientId) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                            tint = colors.textSecondary
                        )
                    }

                    AnimatedVisibility(visible = showClientId) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = clientIdInput,
                                onValueChange = { clientIdInput = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Spotify Client ID") },
                                supportingText = {
                                    Text("Redirect URI: ${BuildConfig.SPOTIFY_REDIRECT_URI}")
                                },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colors.accent,
                                    unfocusedBorderColor = colors.borderSubtle,
                                    focusedTextColor = colors.textPrimary,
                                    unfocusedTextColor = colors.textPrimary,
                                    focusedLabelColor = colors.accent,
                                    unfocusedLabelColor = colors.textSecondary
                                )
                            )
                            OutlinedButton(
                                onClick = { onSaveClientId(clientIdInput.trim()) },
                                modifier = Modifier.align(Alignment.End),
                                border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.6f))
                            ) {
                                Text("Save Client ID", color = colors.textPrimary)
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onContinueOfflineLocal,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = CircleShape,
                border = BorderStroke(1.dp, colors.borderSubtle)
            ) {
                Text("Browse local music without signing in", color = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun SkinChoiceCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    isGlassPreview: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalMystifyColors.current
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected },
        shape = RoundedCornerShape(14.dp),
        color = colors.bgPanel,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) colors.accent else colors.borderSubtle
        )
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (isGlassPreview) {
                            Brush.linearGradient(listOf(Color(0xFF6D55B8), Color(0xFF1B1A3A)))
                        } else {
                            Brush.linearGradient(listOf(Color(0xFF000000), Color(0xFF121212)))
                        }
                    )
            ) {
                if (isGlassPreview) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(8.dp)
                            .fillMaxWidth()
                            .height(14.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.24f))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1ED760))
                    )
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(18.dp)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    minLines = 2
                )
            }
        }
    }
}
