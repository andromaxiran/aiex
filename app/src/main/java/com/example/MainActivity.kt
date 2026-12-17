package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.*
import com.example.ui.theme.GeoLayerTheme
import com.example.viewmodel.GeoViewModel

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
    const val ABOUT = "about"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GeoLayerTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val nav = rememberNavController()
                    val vm: GeoViewModel = viewModel()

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
                            Viewer3DScreen(vm = vm, onBack = { nav.popBackStack() })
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
                                onOpenEditor = { nav.navigate(Routes.EDITOR) }
                            )
                        }
                        composable(Routes.FIELD_MAP) {
                            FieldMapScreen(vm = vm, onBack = { nav.popBackStack() })
                        }
                        composable(Routes.ABOUT) {
                            AboutScreen(onBack = { nav.popBackStack() })
                        }
                    }
                }
            }
        }
    }
}
