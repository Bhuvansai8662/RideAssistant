// Small pop-up asking for a name and a number when you tap "Add Contact".
package com.rideassistant.ui.customize

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rideassistant.data.QuickContact
import com.rideassistant.ui.theme.NightBlue
import com.rideassistant.ui.theme.TextPrimary
import com.rideassistant.ui.theme.TextSecondary

@Composable
fun AddContactDialog(
    onDismiss: () -> Unit,
    onAdd: (QuickContact) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    val canAdd = name.isNotBlank() && number.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NightBlue,
        titleContentColor = TextPrimary,
        title = { Text("Add Contact") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (e.g. Amma)") },
                    singleLine = true,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = number,
                    onValueChange = { number = it },
                    label = { Text("Phone number") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = canAdd,
                onClick = { onAdd(QuickContact(name.trim(), number.trim())) },
            ) { Text("Add", color = if (canAdd) TextPrimary else TextSecondary) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        },
    )
}
