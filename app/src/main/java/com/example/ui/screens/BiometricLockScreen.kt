package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.security.BiometricLockManager

@Composable
fun BiometricLockScreen(
    activity: FragmentActivity,
    discreetMode: Boolean,
    onUnlocked: () -> Unit
) {
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        if (BiometricLockManager.canAuthenticate(activity)) {
            BiometricLockManager.authenticate(
                activity = activity,
                title = if (discreetMode) "Unlock Daily Notes" else "Unlock FloraWell",
                subtitle = "Authenticate with biometrics or your device PIN",
                onSuccess = onUnlocked,
                onError = { errorMessage = it }
            )
        }
    }

    Scaffold { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.widthIn(max = 420.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.app_icon_flora),
                    contentDescription = "Protected Vault",
                    modifier = Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                )
                Text(
                    if (discreetMode) "Daily Notes Locked" else "FloraWell Vault Locked",
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center
                )
                Text(
                    "Your health logs and notes are encrypted on this device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                errorMessage?.let { msg ->
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        if (BiometricLockManager.canAuthenticate(activity)) {
                            errorMessage = null
                            BiometricLockManager.authenticate(
                                activity = activity,
                                title = if (discreetMode) "Unlock Daily Notes" else "Unlock FloraWell",
                                subtitle = "Authenticate with biometrics or your device PIN",
                                onSuccess = onUnlocked,
                                onError = { errorMessage = it }
                            )
                        } else {
                            onUnlocked()
                        }
                    },
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("biometric_unlock_button")
                ) {
                    Icon(Icons.Rounded.Fingerprint, contentDescription = null)
                    Text("  Unlock Vault", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
