package com.example.ui.navigation

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.SettingsInputComponent
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.SettingsInputComponent
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.ui.screens.AddSongScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.MixStudioScreen
import com.example.ui.screens.RecordingsScreen
import com.example.ui.screens.SingStageScreen
import com.example.ui.screens.SongDetailScreen
import com.example.ui.screens.StudioSettingsScreen
import com.example.ui.theme.SpotlightAmber
import com.example.ui.viewmodel.AddSongViewModel
import com.example.ui.viewmodel.StudioViewModel
import kotlinx.serialization.Serializable

@Serializable data object LibraryRoute
@Serializable data object RecordingsRoute
@Serializable data object StudioRigRoute
@Serializable data object AddSongRoute
@Serializable data class SongDetailRoute(val songId: String)
@Serializable data class SingStageRoute(val songId: String)
@Serializable data class MixStudioRoute(val recordingId: String)

private data class TopLevelNavTab(
    val route: Any,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun KaraokeAppShell(
    windowSizeClass: WindowSizeClass,
    studioViewModel: StudioViewModel = viewModel(),
    addSongViewModel: AddSongViewModel = viewModel()
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

    val songs by studioViewModel.songs.collectAsStateWithLifecycle()
    val searchQuery by studioViewModel.searchQuery.collectAsStateWithLifecycle()
    val recordings by studioViewModel.recordings.collectAsStateWithLifecycle()
    val audioRouteState by studioViewModel.audioRouteState.collectAsStateWithLifecycle()
    val defaultOffsetMs by studioViewModel.defaultOffsetMs.collectAsStateWithLifecycle()
    val customEndpointUrl by studioViewModel.customEndpointUrl.collectAsStateWithLifecycle()
    val storageBytes by studioViewModel.storageBytes.collectAsStateWithLifecycle()

    val tabs = listOf(
        TopLevelNavTab(
            route = LibraryRoute,
            labelRes = R.string.nav_library,
            selectedIcon = Icons.Filled.LibraryMusic,
            unselectedIcon = Icons.Outlined.LibraryMusic,
            testTag = "nav_tab_library"
        ),
        TopLevelNavTab(
            route = RecordingsRoute,
            labelRes = R.string.nav_recordings,
            selectedIcon = Icons.Filled.VideoLibrary,
            unselectedIcon = Icons.Outlined.VideoLibrary,
            testTag = "nav_tab_recordings"
        ),
        TopLevelNavTab(
            route = StudioRigRoute,
            labelRes = R.string.nav_studio,
            selectedIcon = Icons.Filled.SettingsInputComponent,
            unselectedIcon = Icons.Outlined.SettingsInputComponent,
            testTag = "nav_tab_audio_rig"
        )
    )

    val isTopLevel = currentDest == null ||
        currentDest.hasRoute(LibraryRoute::class) ||
        currentDest.hasRoute(RecordingsRoute::class) ||
        currentDest.hasRoute(StudioRigRoute::class)

    val useNavRail = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact

    fun navigateTopTab(route: Any) {
        navController.navigate(route) {
            popUpTo(LibraryRoute) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (isTopLevel && !useNavRail) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    tabs.forEach { tab ->
                        val selected = currentDest?.hasRoute(tab.route::class) == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateTopTab(tab.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = stringResource(tab.labelRes)
                                )
                            },
                            label = { Text(stringResource(tab.labelRes)) },
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (currentDest?.hasRoute(LibraryRoute::class) == true) {
                FloatingActionButton(
                    onClick = { navController.navigate(AddSongRoute) },
                    containerColor = SpotlightAmber,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("fab_add_song")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add new song")
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (isTopLevel) innerPadding else androidx.compose.foundation.layout.PaddingValues())
        ) {
            if (isTopLevel && useNavRail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    tabs.forEach { tab ->
                        val selected = currentDest?.hasRoute(tab.route::class) == true
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateTopTab(tab.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = stringResource(tab.labelRes)
                                )
                            },
                            label = { Text(stringResource(tab.labelRes)) },
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
            }

            NavHost(
                navController = navController,
                startDestination = LibraryRoute,
                modifier = Modifier.weight(1f)
            ) {
                composable<LibraryRoute> {
                    LibraryScreen(
                        songs = songs,
                        searchQuery = searchQuery,
                        audioRouteState = audioRouteState,
                        onSearchChange = studioViewModel::updateSearchQuery,
                        onAddSongClick = { navController.navigate(AddSongRoute) },
                        onSongClick = { songId -> navController.navigate(SongDetailRoute(songId)) },
                        onSingClick = { songId -> navController.navigate(SingStageRoute(songId)) },
                        onDeleteSong = studioViewModel::deleteSong,
                        onOpenAudioRig = { navigateTopTab(StudioRigRoute) }
                    )
                }

                composable<RecordingsRoute> {
                    RecordingsScreen(
                        recordings = recordings,
                        onOpenMixStudio = { recId -> navController.navigate(MixStudioRoute(recId)) },
                        onDeleteRecording = studioViewModel::deleteRecording
                    )
                }

                composable<StudioRigRoute> {
                    StudioSettingsScreen(
                        routeState = audioRouteState,
                        defaultOffsetMs = defaultOffsetMs,
                        customEndpointUrl = customEndpointUrl,
                        storageBytes = storageBytes,
                        onSelectInput = studioViewModel::selectInputDevice,
                        onRefreshRoutes = studioViewModel::refreshAudioRoutes,
                        onDefaultOffsetChange = studioViewModel::setDefaultLatencyOffset,
                        onSaveCustomEndpoint = studioViewModel::setCustomSeparationEndpoint
                    )
                }

                composable<AddSongRoute> {
                    AddSongScreen(
                        viewModel = addSongViewModel,
                        onBack = { navController.popBackStack() },
                        onSongPrepared = { songId ->
                            studioViewModel.refreshStorageUsage()
                            navController.navigate(SongDetailRoute(songId)) {
                                popUpTo(AddSongRoute) { inclusive = true }
                            }
                        }
                    )
                }

                composable<SongDetailRoute> { entry ->
                    val route = entry.toRoute<SongDetailRoute>()
                    SongDetailScreen(
                        songId = route.songId,
                        studioViewModel = studioViewModel,
                        onBack = { navController.popBackStack() },
                        onStartSinging = { songId -> navController.navigate(SingStageRoute(songId)) }
                    )
                }

                composable<SingStageRoute> { entry ->
                    val route = entry.toRoute<SingStageRoute>()
                    SingStageScreen(
                        songId = route.songId,
                        studioViewModel = studioViewModel,
                        onBack = { navController.popBackStack() },
                        onRecordingFinished = { recordingId ->
                            navController.navigate(MixStudioRoute(recordingId)) {
                                popUpTo(SingStageRoute(route.songId)) { inclusive = true }
                            }
                        }
                    )
                }

                composable<MixStudioRoute> { entry ->
                    val route = entry.toRoute<MixStudioRoute>()
                    MixStudioScreen(
                        recordingId = route.recordingId,
                        studioViewModel = studioViewModel,
                        onBack = { navController.popBackStack() },
                        onDiscarded = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}
