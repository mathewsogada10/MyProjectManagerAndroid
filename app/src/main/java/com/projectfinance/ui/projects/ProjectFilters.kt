package com.projectfinance.ui.projects

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun ProjectFilters(summary: String, content: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Project filters", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                TextButton(
                    onClick = {
                        if (expanded) {
                            focus.clearFocus()
                            keyboard?.hide()
                        }
                        expanded = !expanded
                    },
                    modifier = Modifier.testTag("project-filters-toggle").semantics {
                        stateDescription = if (expanded) "Expanded" else "Collapsed"
                    }
                ) { Text(if (expanded) "Hide filters" else "Show filters") }
            }
            Text(summary, Modifier.testTag("project-filter-summary"), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (expanded) content()
        }
    }
}
