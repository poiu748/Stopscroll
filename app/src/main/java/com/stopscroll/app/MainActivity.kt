package com.stopscroll.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.stopscroll.app.data.AccountRole
import com.stopscroll.app.data.remote.ApiCallback
import com.stopscroll.app.data.remote.StopScrollRepository
import com.stopscroll.app.ui.screens.HomeScreen
import com.stopscroll.app.ui.screens.LoginScreen
import com.stopscroll.app.ui.screens.SettingsScreen
import com.stopscroll.app.ui.screens.SignUpScreen
import com.stopscroll.app.ui.theme.StopScrollTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            StopScrollTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    StopScrollAppNav()
                }
            }
        }
    }
}

@Composable
fun StopScrollAppNav() {
    val context = LocalContext.current
    val navController = rememberNavController()
    val repository = remember(context) { StopScrollRepository(context) }
    val sessionStore = remember(repository) { repository.getSessionStore() }
    var account by remember { mutableStateOf(sessionStore.account) }
    val accountRole = account?.role?.let {
        runCatching { AccountRole.valueOf(it) }.getOrDefault(AccountRole.NORMAL_USER)
    } ?: AccountRole.NORMAL_USER

    NavHost(
        navController = navController,
        startDestination = if (account == null) "login" else "home"
    ) {
        composable("login") {
            LoginScreen(
                onLoginSuccess = {
                    account = sessionStore.account
                    navController.navigate("home") {
                        popUpTo("login") { inclusive = true }
                    }
                },
                onNavigateToSignUp = {
                    navController.navigate("signup")
                    },
                    onContinueAsGuest = {
                        navController.navigate("guest") {
                            popUpTo("login") { inclusive = true }
                        }
                }
            )
        }
        composable("signup") {
            SignUpScreen(
                onNavigateBack = { navController.popBackStack() },
                onSignUpSuccess = {
                    account = sessionStore.account
                    navController.navigate("home") {
                        popUpTo("login") { inclusive = true }
                    }
                }
            )
        }
        composable("home") {
            HomeScreen(
                accountRole = accountRole,
                account = account,
                onNavigateToSettings = { navController.navigate("settings") },
                onLogout = {
                    repository.logout(logoutCallback {
                        account = null
                        navController.navigate("login") {
                            popUpTo(0) { inclusive = true }
                        }
                    })
                }
            )
        }
        composable("guest") {
            HomeScreen(
                accountRole = AccountRole.NORMAL_USER,
                account = null,
                onNavigateToSettings = { navController.navigate("signup") },
                onCreateAccount = { navController.navigate("signup") },
                onLogout = {
                    navController.navigate("login") {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }
        composable("settings") {
            SettingsScreen(
                accountRole = accountRole,
                onNavigateBack = { navController.popBackStack() },
                onLogout = {
                    repository.logout(logoutCallback {
                        account = null
                        navController.navigate("login") {
                            popUpTo(0) { inclusive = true }
                        }
                    })
                }
            )
        }
    }
}

private fun logoutCallback(onComplete: () -> Unit) = object : ApiCallback<Void> {
    override fun onSuccess(value: Void?) = onComplete()
    override fun onError(message: String) = onComplete()
}
