package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ai.configureAppCheck
import com.example.ui.screens.*
import com.example.ui.theme.GeoLayerTheme
import com.example.viewmodel.GeoViewModel
import kotlinx.coroutines.flow.MutableStateFlow

object Routes {
    const val HOME = "home"
    const val PROJECTS = "projects"
    const val EDITOR = "editor"
    const val LAYERS = "layers"
    const val BOREHOLES = "boreholes"
    const val VIEWER_3D = "viewer3d"
    const val EXPORT = "export"
    const val DATABASE = "database"
    const val CALCULATORS = "calculators"
    const val CLINO = "clino"
    const val FIELD_MAP = "field_map"
    const val ROCK_ID = "rock_id"
    const val FAULT_ID = "fault_id"
    const val ROAD_ROUTING = "road_routing"
    const val MINING_LAWS = "mining_laws"
    const val ABOUT = "about"
}

class MainActivity : ComponentActivity() {

    private val incomingFileUri = MutableStateFlow<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        captureIntentUri(intent)

        setContent {
            GeoLayerTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val nav = rememberNavController()
                    val vm: GeoViewModel = viewModel()
                    val pendingUri by incomingFileUri.collectAsStateWithLifecycle()

                    LaunchedEffect(pendingUri) {
                        val uri = pendingUri ?: return@LaunchedEffect
                        incomingFileUri.value = null
                        vm.importKmlOrKmzUri(this@MainActivity, uri)
                        nav.navigate(Routes.FIELD_MAP) {
                            launchSingleTop = true
                        }
                    }

                    NavHost(navController = nav, startDestination = Routes.HOME) {
                        composable(Routes.HOME) {
                            HomeScreen(vm = vm, onNavigate = { nav.navigate(it) })
                        }
                        composable(Routes.PROJECTS) {
                            ProjectsScreen(
                                vm = vm,
                                onBack = { nav.popBackStack() },
                                onOpenEditor = { nav.navigate(Routes.EDITOR) }
                            )
                        }
                        composable(Routes.EDITOR) {
                            CrossSectionEditorScreen(
                                vm = vm,
                                onBack = { nav.popBackStack() },
                                onExport = { nav.navigate(Routes.EXPORT) },
                                onOpenClino = { nav.navigate(Routes.CLINO) }
                            )
                        }
                        composable(Routes.LAYERS) {
                            LayerManagerScreen(vm = vm, onBack = { nav.popBackStack() })
                        }
                        composable(Routes.BOREHOLES) {
                            BoreholeScreen(vm = vm, onBack = { nav.popBackStack() })
                        }
                        composable(Routes.VIEWER_3D) {
                            Viewer3DScreen(
                                vm = vm,
                                onBack = { nav.popBackStack() },
                                onOpenBoreholes = { nav.navigate(Routes.BOREHOLES) }
                            )
                        }
                        composable(Routes.EXPORT) {
                            ExportScreen(vm = vm, onBack = { nav.popBackStack() })
                        }
                        composable(Routes.DATABASE) {
                            GeoDatabaseScreen(vm = vm, onBack = { nav.popBackStack() })
                        }
                        composable(Routes.CALCULATORS) {
                            CalculatorsScreen(onBack = { nav.popBackStack() })
                        }
                        composable(Routes.CLINO) {
                            ClinoScreen(
                                vm = vm,
                                onBack = { nav.popBackStack() },
                                onOpenEditor = { nav.navigate(Routes.EDITOR) },
                                onOpenMap = {
                                    nav.navigate(Routes.FIELD_MAP) {
                                        launchSingleTop = true
                                    }
                                }
                            )
                        }
                        composable(Routes.FIELD_MAP) {
                            FieldMapScreen(vm = vm, onBack = { nav.popBackStack() })
                        }
                        composable(Routes.ROCK_ID) {
                            RockIdentifierScreen(
                                vm = vm,
                                onBack = { nav.popBackStack() },
                                onOpenEditor = { nav.navigate(Routes.EDITOR) },
                                onOpenMap = {
                                    nav.navigate(Routes.FIELD_MAP) {
                                        launchSingleTop = true
                                    }
                                }
                            )
                        }
                        composable(Routes.FAULT_ID) {
                            FaultIdentifierScreen(
                                vm = vm,
                                onBack = { nav.popBackStack() },
                                onOpenEditor = { nav.navigate(Routes.EDITOR) },
                                onOpenMap = {
                                    nav.navigate(Routes.FIELD_MAP) {
                                        launchSingleTop = true
                                    }
                                }
                            )
                        }
                        composable(Routes.ROAD_ROUTING) {
                            RoadRoutingScreen(
                                vm = vm,
                                onBack = { nav.popBackStack() },
                                onOpenMap = {
                                    nav.navigate(Routes.FIELD_MAP) {
                                        launchSingleTop = true
                                    }
                                }
                            )
                        }
                        composable(Routes.MINING_LAWS) {
                            MiningLawsScreen(onBack = { nav.popBackStack() })
                        }
                        composable(Routes.ABOUT) {
                            AboutScreen(onBack = { nav.popBackStack() })
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureIntentUri(intent)
    }

    private fun captureIntentUri(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { uri ->
                incomingFileUri.value = uri
            }
        }
    }
}

