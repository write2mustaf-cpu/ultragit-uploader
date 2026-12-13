package dev.ultragit.uploader.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.ultragit.uploader.R
import dev.ultragit.uploader.ui.theme.glass
import androidx.compose.foundation.shape.RoundedCornerShape

private data class NavItem(val route: String, val label: Int, val icon: ImageVector)

private val items = listOf(
    NavItem("home", R.string.nav_home, Icons.Filled.Home),
    NavItem("files", R.string.nav_files, Icons.Filled.Folder),
    NavItem("uploads", R.string.nav_uploads, Icons.Filled.CloudUpload),
    NavItem("repos", R.string.nav_repos, Icons.Filled.Storage),
    NavItem("settings", R.string.nav_settings, Icons.Filled.Settings)
)

@Composable
fun AppBottomBar(current: String, onNavigate: (String) -> Unit) {
    NavigationBar(
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        modifier = Modifier
            .glass(shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp), strong = true)
    ) {
        items.forEach { item ->
            NavigationBarItem(
                selected = current == item.route,
                onClick = { onNavigate(item.route) },
                icon = {
                    Icon(
                        item.icon,
                        contentDescription = stringResource(item.label),
                        modifier = Modifier.size(22.dp)
                    )
                },
                label = { Text(stringResource(item.label), style = MaterialTheme.typography.labelSmall) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}
