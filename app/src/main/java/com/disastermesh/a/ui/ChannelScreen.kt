package com.disastermesh.a.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import com.disastermesh.a.channel.ChannelKeyDerivation

/**
 * Joining a channel just derives its key locally (`ChannelKeyDerivation`) —
 * there is no server-side join to call.
 */
@Composable
fun ChannelScreen(
    joinedChannelName: String?,
    broadcastMessages: List<ChatMessageUiState>,
    onJoin: (channelName: String, derivedKey: ByteArray) -> Unit,
    onSend: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (joinedChannelName == null) {
            var channelName by remember { mutableStateOf("") }
            Row(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                OutlinedTextField(value = channelName, onValueChange = { channelName = it })
                Button(onClick = {
                    if (channelName.isNotBlank()) {
                        onJoin(channelName, ChannelKeyDerivation.deriveKey(channelName))
                    }
                }) {
                    Text("Join")
                }
            }
        } else {
            Text(text = "Channel: $joinedChannelName", modifier = Modifier.padding(8.dp))
            ChatScreen(messages = broadcastMessages, onSend = onSend)
        }
    }
}
