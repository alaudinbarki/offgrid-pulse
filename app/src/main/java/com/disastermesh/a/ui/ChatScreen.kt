package com.disastermesh.a.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.Button
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.disastermesh.a.receipts.DeliveryStatus

data class ChatMessageUiState(
    val envelopeId: String,
    val text: String,
    val outgoing: Boolean,
    val status: DeliveryStatus?,
)

@Composable
fun ChatScreen(messages: List<ChatMessageUiState>, onSend: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            items(messages, key = { it.envelopeId }) { message ->
                Row(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                    Text(text = message.text, modifier = Modifier.padding(end = 8.dp))
                    if (message.outgoing) {
                        MessageStatusBadge(message.status)
                    }
                }
            }
        }
        var draft by remember { mutableStateOf("") }
        Row(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
            OutlinedTextField(value = draft, onValueChange = { draft = it })
            Button(onClick = {
                if (draft.isNotBlank()) {
                    onSend(draft)
                    draft = ""
                }
            }) {
                Text("Send")
            }
        }
    }
}
