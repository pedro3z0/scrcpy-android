package app.p3dr0.scrcpyclient.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.animation.*
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import app.p3dr0.scrcpyclient.R
import app.p3dr0.scrcpyclient.adb.AdbOperationState
import app.p3dr0.scrcpyclient.ui.viewmodel.ConnectionViewModel


object MainRoutes {
    const val CONNECT = "connect"
    const val SETTINGS = "settings"
    const val LOGS = "logs"
    const val ABOUT = "about"
    const val GAMEPAD_CUSTOM = "gamepad_custom"
    const val MACRO_MGMT = "macro_mgmt"
    const val CONTROL_CUSTOM = "control_custom"
    const val MACRO_EDIT = "macro_edit/{macroName}"

    /**
     * Constructs the navigation route for editing a macro.
     *
     * @param macroName The name of the macro to edit or "_new_".
     * @return The formatted route string.
     */
    fun macroEdit(macroName: String) = "macro_edit/$macroName"
}


@Composable
fun MainScreen(
    onNavigateToMirror: (host: String, port: Int, enableAudio: Boolean, enableControl: Boolean) -> Unit,
    onNavigateToControlCustomization: () -> Unit,
    viewModel: ConnectionViewModel = hiltViewModel()
) {
    val navController = rememberNavController()
    val isConnecting by viewModel.isConnecting.collectAsStateWithLifecycle()
    val adbState by viewModel.adbState.collectAsStateWithLifecycle()
    
    // UI is considered "busy" during certain ADB states
    val isBusy = isConnecting || (
        adbState !is AdbOperationState.Idle && 
        adbState !is AdbOperationState.Ready && 
        adbState !is AdbOperationState.Error && 
        adbState !is AdbOperationState.MethodAvailable
    )

    val navItems = listOf(
        Triple(MainRoutes.CONNECT, Icons.Default.Cast, R.string.nav_connect),
        Triple(MainRoutes.SETTINGS, Icons.Default.Settings, R.string.nav_settings),
        Triple(MainRoutes.LOGS, Icons.Default.BugReport, R.string.nav_logs),
        Triple(MainRoutes.ABOUT, Icons.Default.Info, R.string.nav_about)
    )

    Scaffold(
        bottomBar = {
            AnimatedVisibility(
                visible = !isBusy,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
            ) {
                NavigationBar {
                    val navBackStackEntry by navController.currentBackStackEntryAsState()
                    val currentDestination = navBackStackEntry?.destination

                    navItems.forEach { (route, icon, labelRes) ->
                        NavigationBarItem(
                            // The label already provides the semantics: a
                            // content description on the icon would duplicate it.
                            icon = { Icon(icon, contentDescription = null) },
                            label = { Text(stringResource(labelRes)) },
                            selected = currentDestination?.hierarchy?.any { it.route == route } == true,
                            enabled = !isBusy,
                            onClick = {
                                if (!isBusy) {
                                    navController.navigate(route) {
                                        // Pop up to the start destination of the graph to avoid building up a large stack
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = MainRoutes.CONNECT,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(MainRoutes.CONNECT) {
                ConnectionScreen(
                    onConnect = onNavigateToMirror,
                    viewModel = viewModel
                )
            }
            composable(MainRoutes.SETTINGS) {
                SettingsScreen(
                    onNavigateToGamepadCustom = { navController.navigate(MainRoutes.GAMEPAD_CUSTOM) },
                    onNavigateToMacroManagement = { navController.navigate(MainRoutes.MACRO_MGMT) },
                    onNavigateToControlCustom = onNavigateToControlCustomization,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            composable(MainRoutes.LOGS) {
                LogsScreen()
            }
            composable(MainRoutes.ABOUT) {
                AboutScreen()
            }
            composable(MainRoutes.GAMEPAD_CUSTOM) {
                GamepadCustomizationScreen(
                    viewModel = hiltViewModel(),
                    onBack = { navController.popBackStack() }
                )
            }
            composable(MainRoutes.MACRO_MGMT) {
                MacroManagementScreen(
                    onBack = { navController.popBackStack() },
                    onNavigateToEditMacro = { macroName ->
                        navController.navigate(MainRoutes.macroEdit(macroName))
                    }
                )
            }
            composable(
                route = MainRoutes.MACRO_EDIT,
                arguments = listOf(
                    androidx.navigation.navArgument("macroName") { type = androidx.navigation.NavType.StringType }
                )
            ) { backStackEntry ->
                val macroName = backStackEntry.arguments?.getString("macroName") ?: ""
                MacroEditorScreen(
                    macroName = macroName,
                    onBack = { navController.popBackStack() }
                )
            }

        }
    }
}


