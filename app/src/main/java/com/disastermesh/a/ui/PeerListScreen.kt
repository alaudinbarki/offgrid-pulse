package com.disastermesh.a.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Which radio a discovered peer was last heard on. */
enum class PeerTransport { BLE, WIFI_DIRECT, WIFI_AWARE }

data class PeerUiState(
    val peerId: String,
    val displayName: String,
    val transport: PeerTransport,
)

@Composable
fun PeerListScreen(peers: List<PeerUiState>, onPeerSelected: (PeerUiState) -> Unit) {
    LazyColumn(modifier = Modifier.fillMaxWidth()) {
        items(peers, key = { it.peerId }) { peer ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPeerSelected(peer) }
                    .padding(16.dp),
            ) {
                Text(text = peer.displayName)
                Text(text = peer.transport.name)
            }
        }
    }
}
