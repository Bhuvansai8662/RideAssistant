// Screen 2: "Customize".
// Lets you type your wake word and manage quick contacts (add / remove).
// The screen does not store anything itself: the values and the change functions come
// from outside ("state hoisting"), which keeps this file simple and easy to test.
package com.rideassistant.ui.customize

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rideassistant.data.QuickContact
import com.rideassistant.data.SampleData
import com.rideassistant.ui.components.GlassButton
import com.rideassistant.ui.components.GlassCard
import com.rideassistant.ui.components.GlassIconCircle
import com.rideassistant.ui.theme.GlowBlue
import com.rideassistant.ui.theme.GlowViolet
import com.rideassistant.ui.theme.RideText
import com.rideassistant.ui.theme.TextPrimary
import com.rideassistant.ui.theme.TextSecondary

@Composable
fun CustomizeScreen(
    wakeWord: String,
    onWakeWordChange: (String) -> Unit,
    earbudsMic: Boolean,
    onEarbudsMicChange: (Boolean) -> Unit,
    contacts: List<QuickContact>,
    onAddContact: (QuickContact) -> Unit,
    onRemoveContact: (QuickContact) -> Unit,
    onBack: () -> Unit,
    onSaveAndContinue: () -> Unit,
) {
    var showAddDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding() // lift the screen above the keyboard so the text field stays visible
            .padding(horizontal = 20.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(12.dp))
            GlassIconCircle(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Customize",
                style = RideText.ScreenTitle,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Set up your Ride Assistant",
                style = RideText.Caption,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(22.dp))

            WakeWordCard(wakeWord = wakeWord, onWakeWordChange = onWakeWordChange)
            Spacer(Modifier.height(16.dp))
            EarbudsMicCard(on = earbudsMic, onChange = onEarbudsMicChange)
            Spacer(Modifier.height(16.dp))
            QuickContactsCard(
                contacts = contacts,
                onAddClick = { showAddDialog = true },
                onRemove = onRemoveContact,
            )
        }

        Spacer(Modifier.height(16.dp))
        // A blank wake word would leave the assistant with nothing to listen for
        GlassButton(
            text = "Save & Continue",
            onClick = onSaveAndContinue,
            enabled = wakeWord.isNotBlank(),
        )
        Spacer(Modifier.height(24.dp))
    }

    if (showAddDialog) {
        AddContactDialog(
            onDismiss = { showAddDialog = false },
            onAdd = {
                onAddContact(it)
                showAddDialog = false
            },
        )
    }
}

/** Card with the text field where you type the word that wakes the assistant. */
@Composable
private fun WakeWordCard(wakeWord: String, onWakeWordChange: (String) -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 28.dp) {
        Column(modifier = Modifier.padding(16.dp)) {
            CardHeader(
                icon = Icons.Rounded.Mic,
                title = "Wake Word",
                subtitle = "Say this to activate the assistant",
            )
            Spacer(Modifier.height(14.dp))

            GlassCard(modifier = Modifier.fillMaxWidth().height(52.dp), cornerRadius = 26.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicTextField(
                        value = wakeWord,
                        onValueChange = onWakeWordChange,
                        singleLine = true,
                        textStyle = RideText.Body,
                        cursorBrush = SolidColor(TextPrimary),
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

/** Switch: hear the wake word through the earbuds' mic (works from a pocket, but music sounds like a call). */
@Composable
private fun EarbudsMicCard(on: Boolean, onChange: (Boolean) -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 28.dp) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                CardHeader(
                    icon = Icons.Rounded.Mic,
                    title = "Earbuds mic",
                    subtitle = if (on) "On: hears you from a pocket. Music sounds like a call while riding."
                    else "Off: music stays stereo, but the phone must hear you.",
                )
            }
            Switch(checked = on, onCheckedChange = onChange)
        }
    }
}

/** Card listing the people you can call by voice, with delete buttons and an "Add Contact" button. */
@Composable
private fun QuickContactsCard(
    contacts: List<QuickContact>,
    onAddClick: () -> Unit,
    onRemove: (QuickContact) -> Unit,
) {
    GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 28.dp) {
        Column(modifier = Modifier.padding(16.dp)) {
            CardHeader(
                icon = Icons.Rounded.Groups,
                title = "Quick Contacts",
                subtitle = "Call or message with your voice",
            )
            Spacer(Modifier.height(10.dp))

            contacts.forEach { contact ->
                ContactRow(contact = contact, onRemove = { onRemove(contact) })
            }

            Spacer(Modifier.height(8.dp))
            GlassCard(
                modifier = Modifier.fillMaxWidth().height(50.dp),
                cornerRadius = 25.dp,
                onClick = onAddClick,
            ) {
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Add Contact", style = RideText.Body)
                }
            }
        }
    }
}

/** Icon badge + title + small subtitle, used at the top of each card. */
@Composable
private fun CardHeader(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        GlassIconCircle(icon = icon, contentDescription = null, size = 40.dp, iconSize = 20.dp)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = RideText.CardTitle)
            Text(subtitle, style = RideText.Caption)
        }
    }
}

/** One contact line: round letter avatar, name, number, delete button. */
@Composable
private fun ContactRow(contact: QuickContact, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Avatar: first letter of the name on a blue-violet gradient circle
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(GlowBlue, GlowViolet))),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                contact.name.take(1).uppercase(),
                style = RideText.CardTitle,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(contact.name, style = RideText.Body)
            // The sample numbers are only for show: those people are found in the phone book by name.
            val numberText = if (SampleData.isPlaceholder(contact.number)) "Uses the number in your phone contacts" else contact.number
            Text(numberText, style = RideText.Caption)
        }
        Icon(
            imageVector = Icons.Rounded.DeleteOutline,
            contentDescription = "Remove ${contact.name}",
            tint = TextSecondary,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(onClick = onRemove)
                .padding(8.dp),
        )
    }
}
