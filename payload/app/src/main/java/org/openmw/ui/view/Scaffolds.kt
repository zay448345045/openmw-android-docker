package org.openmw.ui.view

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.launch

@Composable
fun RtlScaffold(
    rtlContent: @Composable (content: @Composable () -> Unit) -> Unit,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl ) {
        rtlContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr ) {
                content()
            }
        }
    }
}

@Composable
fun RtlRowScopeScaffold(
    rtlContent: @Composable (content: @Composable RowScope.() -> Unit) -> Unit,
    content: @Composable RowScope.() -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl ) {
        rtlContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr ) {
                content()
            }
        }
    }
}