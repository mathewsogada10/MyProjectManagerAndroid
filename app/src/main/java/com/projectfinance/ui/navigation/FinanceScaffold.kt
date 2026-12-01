package com.projectfinance.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.projectfinance.domain.Snapshot
import com.projectfinance.domain.str
import kotlinx.coroutines.launch

private data class Destination(val title: String, val icon: ImageVector)
private val destinations = listOf(
    Destination("Dashboard", Icons.Default.Home),
    Destination("Projects", Icons.Default.Build),
    Destination("Revenue", Icons.Default.AddCircle),
    Destination("Expenses", Icons.Default.ShoppingCart),
    Destination("Categories", Icons.AutoMirrored.Filled.List),
    Destination("Transfer", Icons.Default.Share),
    Destination("Settings", Icons.Default.Settings)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinanceScaffold(state: Snapshot, screen: String, busy: Boolean, navigate: (String) -> Unit, content: @Composable (PaddingValues) -> Unit) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    BackHandler(enabled = drawer.isOpen || screen != "Dashboard") {
        if (drawer.isOpen) scope.launch { drawer.close() } else navigate("Dashboard")
    }
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = !busy,
        drawerContent = {
            ModalDrawerSheet(Modifier.widthIn(max = 320.dp)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp)) {
                    Column(Modifier.padding(16.dp, 24.dp)) {
                        Icon(Icons.Default.Home, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.height(16.dp))
                        Text("Project Finance", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(state.workspace.str("name"), style = MaterialTheme.typography.titleSmall)
                        Text("${state.workspace.str("currency")} · Private offline workspace", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider(Modifier.padding(bottom = 12.dp))
                    destinations.forEach { destination ->
                        if (destination.title == "Transfer") HorizontalDivider(Modifier.padding(vertical = 12.dp))
                        NavigationDrawerItem(
                            label = { Text(destination.title) },
                            selected = screen == destination.title,
                            icon = { Icon(destination.icon, contentDescription = null) },
                            modifier = Modifier.padding(vertical = 2.dp).testTag("destination-${destination.title}"),
                            onClick = {
                                if (!busy) {
                                    navigate(destination.title)
                                    scope.launch { drawer.close() }
                                }
                            }
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                    Text("Your projects. A clearer picture.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Column { Text(screen, fontWeight = FontWeight.SemiBold); Text(state.workspace.str("name"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
                    navigationIcon = { IconButton(enabled = !busy, onClick = { scope.launch { drawer.open() } }) { Icon(Icons.Default.Menu, contentDescription = "Open navigation menu") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
                )
            },
            content = content
        )
    }
}
