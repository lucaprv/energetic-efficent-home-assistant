package com.energeticefficiency.fortis.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.energeticefficiency.fortis.Format
import com.energeticefficiency.fortis.Labels
import com.energeticefficiency.fortis.UiState
import com.energeticefficiency.fortis.core.Profile

private val profile by lazy { Profile.loadResource() }

/** Every value read from the inverter, grouped like the register profile. */
@Composable
fun DataScreen(state: UiState, modifier: Modifier = Modifier) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val groups = remember(showAll) {
        profile.items
            .filter { !it.writable && (showAll || it.enabled) }
            .groupBy { it.group }
    }
    LazyColumn(modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                FilterChip(selected = showAll, onClick = { showAll = !showAll }, label = { Text("Mostra anche i dati avanzati") })
            }
        }
        groups.forEach { (group, items) ->
            item(key = "g_$group") {
                Text(
                    Labels.group(group),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                )
            }
            items(items, key = { it.key }) { item ->
                Column {
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                        Text(Labels.name(item), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            Format.value(item, state.data[item.key]),
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.End,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
