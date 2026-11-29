package com.yikwing.ykquickdev.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.yikwing.ykquickdev.ui.theme.PermanentMarkerRegular
import com.yikwing.ykquickdev.ui.utils.setRoot
import kotlinx.serialization.Serializable

@Serializable
data object AuthRegisterRoute : NavKey

fun EntryProviderScope<NavKey>.authRegisterEntry(navigator: NavBackStack<NavKey>) {
    entry<AuthRegisterRoute> {
        AuthRegisterScreen(
            navigationToHome = dropUnlessResumed { navigator.setRoot(MainRoute) },
        )
    }
}

@Composable
fun AuthRegisterScreen(navigationToHome: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        Text(
            "AuthRegister",
            fontFamily = PermanentMarkerRegular,
            fontSize = 24.sp,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.clickable { navigationToHome() },
        )
    }
}
