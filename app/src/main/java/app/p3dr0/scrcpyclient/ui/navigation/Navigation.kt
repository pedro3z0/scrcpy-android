package app.p3dr0.scrcpyclient.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.p3dr0.scrcpyclient.ui.screens.MainScreen
import app.p3dr0.scrcpyclient.ui.screens.MirrorScreen
import app.p3dr0.scrcpyclient.ui.screens.SettingsScreen
import app.p3dr0.scrcpyclient.ui.screens.GamepadCustomizationScreen
import app.p3dr0.scrcpyclient.ui.screens.MacroManagementScreen
import app.p3dr0.scrcpyclient.ui.screens.ControlCustomizationScreen
import app.p3dr0.scrcpyclient.ui.screens.MacroEditorScreen
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel

/**
 * Navigation routes for the app.
 */
object Routes {
    const val MAIN = "main"
    const val MIRROR = "mirror/{host}/{port}/{enableAudio}/{enableControl}"
    const val SETTINGS = "settings"
    const val GAMEPAD_CUSTOMIZATION = "gamepad_customization"
    const val MACRO_MANAGEMENT = "macro_management"
    const val CONTROL_CUSTOMIZATION = "control_customization"
    const val MACRO_EDIT = "macro_edit/{macroName}"
    
    // Path segments must be URI-encoded: macro names are user-provided and may
    // contain '/', '%', spaces, etc., which would otherwise corrupt the route.
    fun mirror(host: String, port: Int, enableAudio: Boolean, enableControl: Boolean) = 
        "mirror/${android.net.Uri.encode(host)}/$port/$enableAudio/$enableControl"

    fun macroEdit(macroName: String) = "macro_edit/${android.net.Uri.encode(macroName)}"
}

/**
 * Main navigation host for the scrcpy client.
 * Defines all navigation destinations and their transitions.
 */
@Composable
fun ScrcpyNavHost() {
    val navController = rememberNavController()
    
    NavHost(
        navController = navController,
        startDestination = Routes.MAIN
    ) {
        composable(Routes.MAIN) {
            MainScreen(
                onNavigateToMirror = { host, port, enableAudio, enableControl ->
                    navController.navigate(Routes.mirror(host, port, enableAudio, enableControl))
                },
                onNavigateToControlCustomization = {
                    navController.navigate(Routes.CONTROL_CUSTOMIZATION)
                }
            )
        }
        
        composable(
            route = Routes.MIRROR,
            arguments = listOf(
                navArgument("host") { type = NavType.StringType },
                navArgument("port") { type = NavType.IntType },
                navArgument("enableAudio") { type = NavType.BoolType },
                navArgument("enableControl") { type = NavType.BoolType }
            )
        ) { backStackEntry ->
            val host = backStackEntry.arguments?.getString("host") ?: "localhost"
            val port = backStackEntry.arguments?.getInt("port") ?: 27183
            val enableAudio = backStackEntry.arguments?.getBoolean("enableAudio") ?: true
            val enableControl = backStackEntry.arguments?.getBoolean("enableControl") ?: true
            
            MirrorScreen(
                host = host,
                port = port,
                enableAudio = enableAudio,
                enableControl = enableControl,
                onDisconnect = {
                    navController.popBackStack(Routes.MAIN, inclusive = false)
                }
            )
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                onNavigateToGamepadCustom = { navController.navigate(Routes.GAMEPAD_CUSTOMIZATION) },
                onNavigateToMacroManagement = { navController.navigate(Routes.MACRO_MANAGEMENT) },
                onNavigateToControlCustom = { navController.navigate(Routes.CONTROL_CUSTOMIZATION) },
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Routes.CONTROL_CUSTOMIZATION) {
            ControlCustomizationScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Routes.GAMEPAD_CUSTOMIZATION) {
            GamepadCustomizationScreen(
                viewModel = hiltViewModel(),
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.MACRO_MANAGEMENT) {
            MacroManagementScreen(
                onBack = { navController.popBackStack() },
                onNavigateToEditMacro = { macroName ->
                    navController.navigate(Routes.macroEdit(macroName))
                }
            )
        }

        composable(
            route = Routes.MACRO_EDIT,
            arguments = listOf(
                navArgument("macroName") { type = NavType.StringType }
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

