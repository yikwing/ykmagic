package com.yikwing.ykquickdev.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.yikwing.ykquickdev.ui.theme.PermanentMarkerRegular
import com.yikwing.ykquickdev.ui.utils.navigate
import com.yikwing.ykquickdev.viewmodel.AuthLoginViewModel
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data object AuthLoginRoute : NavKey

fun EntryProviderScope<NavKey>.authLoginEntry(navigator: NavBackStack<NavKey>) {
    entry<AuthLoginRoute> {
        val viewModel: AuthLoginViewModel = koinViewModel()
        val name by viewModel.name.collectAsStateWithLifecycle()
        val navigationToRegister = dropUnlessResumed { navigator.navigate(AuthRegisterRoute) }
        AuthLoginScreen(
            name = name,
            onNameClick = {
                viewModel.changeName("changed")
                navigationToRegister()
            },
        )
    }
}

@Composable
fun AuthLoginScreen(
    name: String,
    onNameClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        Text(
            name,
            fontFamily = PermanentMarkerRegular,
            fontSize = 24.sp,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.clickable(onClick = onNameClick),
        )
    }
}
