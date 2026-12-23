package com.example.mpviptv.ui

import android.content.res.Configuration
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import com.example.mpviptv.R
import com.example.mpviptv.data.PlaylistSourceType
import com.example.mpviptv.data.SavedPlaylist
import com.example.mpviptv.model.IptvChannel
import com.example.mpviptv.player.MpvEngineController
import com.example.mpviptv.player.MpvVideoSurface
import com.example.mpviptv.player.PlayerUiState
import com.example.mpviptv.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun SuritTvBrandWordmark(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Surface(
            color = SuritGlacierWhite,
            shape = RoundedCornerShape(9.dp),
            border = BorderStroke(1.dp, SuritOrange.copy(alpha = 0.65f)),
            modifier = Modifier.size(32.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_surittv_mark),
                contentDescription = "SuritTV Logo",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp)
            )
        }
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.ExtraBold)) {
                    append("Surit")
                }
                withStyle(SpanStyle(color = SuritOrange, fontWeight = FontWeight.ExtraBold)) {
                    append("TV")
                }
            },
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IptvScreen(viewModel: IptvViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playerState by viewModel.playerController.state.collectAsStateWithLifecycle()

    var showAddUrlDialog by remember { mutableStateOf(false) }
    var showSavedPlaylistsDialog by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var controlsInteractionTick by remember { mutableIntStateOf(0) }

    val playerFocusRequester = remember { FocusRequester() }
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    BackHandler(enabled = isFullscreen) {
        isFullscreen = false
        controlsVisible = true
        controlsInteractionTick++
    }

    LaunchedEffect(isFullscreen) {
        if (uiState.channels.isNotEmpty()) {
            runCatching { playerFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(controlsVisible, controlsInteractionTick, playerState.isPlaying, playerState.isBuffering) {
        if (controlsVisible && playerState.isPlaying && !playerState.isBuffering) {
            delay(5000)
            controlsVisible = false
        }
    }

    LaunchedEffect(controlsVisible, isFullscreen) {
        if (!controlsVisible && isFullscreen) {
            runCatching { playerFocusRequester.requestFocus() }
        }
    }

    val localFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.loadPlaylistFromUri(it) }
    }

    Scaffold(
        containerColor = SuritNavyDeep,
        modifier = Modifier.onPreviewKeyEvent { keyEvent ->
            val native = keyEvent.nativeKeyEvent
            when (native.keyCode) {
                AndroidKeyEvent.KEYCODE_CHANNEL_UP -> {
                    if (native.action == AndroidKeyEvent.ACTION_DOWN) {
                        viewModel.playNextChannel()
                        controlsVisible = true
                        controlsInteractionTick++
                    }
                    true
                }
                AndroidKeyEvent.KEYCODE_CHANNEL_DOWN -> {
                    if (native.action == AndroidKeyEvent.ACTION_DOWN) {
                        viewModel.playPreviousChannel()
                        controlsVisible = true
                        controlsInteractionTick++
                    }
                    true
                }
                AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (native.action == AndroidKeyEvent.ACTION_DOWN) {
                        viewModel.playerController.togglePlayPause()
                        controlsVisible = true
                        controlsInteractionTick++
                    }
                    true
                }
                else -> false
            }
        },
        topBar = {
            if (!isFullscreen) {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = SuritNavyBar,
                            titleContentColor = SuritGlacierWhite,
                            actionIconContentColor = SuritGlacierWhite
                        ),
                        title = {
                            Column(
                                modifier = Modifier.clickable(
                                    enabled = uiState.savedPlaylists.isNotEmpty(),
                                    onClick = { showSavedPlaylistsDialog = true }
                                )
                            ) {
                                SuritTvBrandWordmark()
                                if (uiState.channels.isNotEmpty()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "${uiState.playlistTitle} • ${uiState.channels.size} ch",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SuritIceMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (uiState.savedPlaylists.size > 1) {
                                            Icon(
                                                imageVector = Icons.Default.ArrowDropDown,
                                                contentDescription = "Switch Playlist",
                                                tint = SuritOrange,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        actions = {
                            if (uiState.activePlaylist?.sourceType == PlaylistSourceType.URL) {
                                IconButton(onClick = { viewModel.refreshActiveUrlPlaylist() }) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Refresh Playlist URL",
                                        tint = SuritGlacierWhite
                                    )
                                }
                            }
                            if (uiState.savedPlaylists.isNotEmpty()) {
                                IconButton(onClick = { showSavedPlaylistsDialog = true }) {
                                    BadgedBox(
                                        badge = {
                                            Badge(
                                                containerColor = SuritOrange,
                                                contentColor = SuritNavyDeep
                                            ) {
                                                Text(
                                                    text = uiState.savedPlaylists.size.toString(),
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Bookmarks,
                                            contentDescription = "Saved Playlists",
                                            tint = SuritGlacierWhite
                                        )
                                    }
                                }
                            }
                            FilledTonalIconButton(
                                onClick = { showAddUrlDialog = true },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = SuritNavyElevated,
                                    contentColor = SuritGlacierWhite
                                )
                            ) {
                                Icon(Icons.Default.Link, contentDescription = "Add M3U / Stream URL")
                            }
                            Spacer(Modifier.width(4.dp))
                            FilledTonalIconButton(
                                onClick = { localFilePicker.launch(arrayOf("*/*")) },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = SuritOrange,
                                    contentColor = SuritNavyDeep
                                )
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = "Import M3U File")
                            }
                            Spacer(Modifier.width(8.dp))
                        }
                    )
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = SuritNavyBorder
                    )
                }
            }
        }
    ) { padding ->
        if (uiState.channels.isEmpty() && !uiState.isLoadingPlaylist) {
            EmptySuritTvWelcome(
                errorMessage = uiState.playlistError,
                onOpenUrlClick = { showAddUrlDialog = true },
                onImportFileClick = { localFilePicker.launch(arrayOf("*/*")) },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            )
        } else if (isLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (isFullscreen) Modifier else Modifier.padding(padding))
            ) {
                PlayerStage(
                    controller = viewModel.playerController,
                    playerState = playerState,
                    activeChannel = uiState.activeChannel,
                    hasMultipleChannels = uiState.channels.size > 1,
                    isFullscreen = isFullscreen,
                    controlsVisible = controlsVisible,
                    playerFocusRequester = playerFocusRequester,
                    onShowControls = {
                        controlsVisible = true
                        controlsInteractionTick++
                    },
                    onToggleControls = {
                        controlsVisible = !controlsVisible
                        controlsInteractionTick++
                    },
                    onInteract = { controlsInteractionTick++ },
                    onPreviousChannel = viewModel::playPreviousChannel,
                    onNextChannel = viewModel::playNextChannel,
                    onToggleFullscreen = {
                        isFullscreen = !isFullscreen
                        controlsVisible = true
                        controlsInteractionTick++
                    },
                    modifier = Modifier
                        .weight(if (isFullscreen) 1f else 0.62f)
                        .fillMaxHeight()
                )

                if (!isFullscreen) {
                    VerticalDivider(color = SuritNavyBorder)
                    ChannelBrowserPane(
                        uiState = uiState,
                        onSearchChange = viewModel::updateSearchQuery,
                        onSelectGroup = viewModel::selectGroup,
                        onSelectChannel = { ch ->
                            viewModel.selectChannel(ch)
                            controlsVisible = true
                            controlsInteractionTick++
                        },
                        modifier = Modifier
                            .weight(0.38f)
                            .fillMaxHeight()
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (isFullscreen) Modifier else Modifier.padding(padding))
            ) {
                PlayerStage(
                    controller = viewModel.playerController,
                    playerState = playerState,
                    activeChannel = uiState.activeChannel,
                    hasMultipleChannels = uiState.channels.size > 1,
                    isFullscreen = isFullscreen,
                    controlsVisible = controlsVisible,
                    playerFocusRequester = playerFocusRequester,
                    onShowControls = {
                        controlsVisible = true
                        controlsInteractionTick++
                    },
                    onToggleControls = {
                        controlsVisible = !controlsVisible
                        controlsInteractionTick++
                    },
                    onInteract = { controlsInteractionTick++ },
                    onPreviousChannel = viewModel::playPreviousChannel,
                    onNextChannel = viewModel::playNextChannel,
                    onToggleFullscreen = {
                        isFullscreen = !isFullscreen
                        controlsVisible = true
                        controlsInteractionTick++
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (isFullscreen) Modifier.fillMaxHeight()
                            else Modifier.aspectRatio(16f / 9f)
                        )
                )

                if (!isFullscreen) {
                    HorizontalDivider(color = SuritNavyBorder)
                    ChannelBrowserPane(
                        uiState = uiState,
                        onSearchChange = viewModel::updateSearchQuery,
                        onSelectGroup = viewModel::selectGroup,
                        onSelectChannel = { ch ->
                            viewModel.selectChannel(ch)
                            controlsVisible = true
                            controlsInteractionTick++
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }
            }
        }
    }

    if (showAddUrlDialog) {
        AddPlaylistUrlDialog(
            onDismiss = { showAddUrlDialog = false },
            onConfirm = { url ->
                showAddUrlDialog = false
                viewModel.loadPlaylistFromUrl(url)
            }
        )
    }

    if (showSavedPlaylistsDialog) {
        SavedPlaylistsDialog(
            playlists = uiState.savedPlaylists,
            activePlaylistId = uiState.activePlaylist?.id,
            onDismiss = { showSavedPlaylistsDialog = false },
            onSelectPlaylist = { selected ->
                showSavedPlaylistsDialog = false
                viewModel.activateSavedPlaylist(selected, resumeLastChannel = false)
            },
            onDeletePlaylist = { toDelete ->
                viewModel.deleteSavedPlaylist(toDelete)
            },
            onAddUrl = {
                showSavedPlaylistsDialog = false
                showAddUrlDialog = true
            },
            onImportFile = {
                showSavedPlaylistsDialog = false
                localFilePicker.launch(arrayOf("*/*"))
            }
        )
    }
}

@Composable
private fun EmptySuritTvWelcome(
    errorMessage: String?,
    onOpenUrlClick: () -> Unit,
    onImportFileClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val importFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { importFocusRequester.requestFocus() }
    }

    Box(
        modifier = modifier
            .background(
                Brush.radialGradient(
                    colors = listOf(SuritNavyCard, SuritNavyDeep),
                    radius = 900f
                )
            )
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = SuritNavyBar.copy(alpha = 0.85f),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, SuritNavyBorder),
            modifier = Modifier.widthIn(max = 430.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(28.dp)
            ) {
                Surface(
                    color = SuritGlacierWhite,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(2.dp, SuritOrange),
                    shadowElevation = 8.dp,
                    modifier = Modifier.size(94.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_surittv_mark),
                        contentDescription = "SuritTV Logo",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp)
                    )
                }

                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.ExtraBold)) {
                            append("Surit")
                        }
                        withStyle(SpanStyle(color = SuritOrange, fontWeight = FontWeight.ExtraBold)) {
                            append("TV")
                        }
                    },
                    style = MaterialTheme.typography.headlineMedium
                )

                Text(
                    text = "Import an M3U playlist file or paste an M3U / stream link. Your playlists stay saved on this device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SuritIceMuted,
                    textAlign = TextAlign.Center
                )

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Button(
                        onClick = onImportFileClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SuritOrange,
                            contentColor = SuritNavyDeep
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.focusRequester(importFocusRequester)
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Import M3U", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = onOpenUrlClick,
                        border = BorderStroke(1.dp, SuritOrange),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = SuritGlacierWhite
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Link, contentDescription = null, tint = SuritOrange)
                        Spacer(Modifier.width(8.dp))
                        Text("Add URL", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedPlaylistsDialog(
    playlists: List<SavedPlaylist>,
    activePlaylistId: String?,
    onDismiss: () -> Unit,
    onSelectPlaylist: (SavedPlaylist) -> Unit,
    onDeletePlaylist: (SavedPlaylist) -> Unit,
    onAddUrl: () -> Unit,
    onImportFile: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SuritNavyBar,
        titleContentColor = SuritGlacierWhite,
        textContentColor = SuritGlacierWhite,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = SuritGlacierWhite,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.size(24.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_surittv_mark),
                        contentDescription = null,
                        modifier = Modifier.padding(2.dp)
                    )
                }
                Text("Saved Playlists (${playlists.size})", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(playlists, key = { it.id }) { item ->
                        val isActive = item.id == activePlaylistId
                        Surface(
                            color = if (isActive) SuritNavyElevated else SuritNavyCard,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                width = if (isActive) 1.5.dp else 1.dp,
                                color = if (isActive) SuritOrange else SuritNavyBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectPlaylist(item) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = when (item.sourceType) {
                                        PlaylistSourceType.FILE -> Icons.Default.Description
                                        PlaylistSourceType.URL -> Icons.Default.Link
                                        PlaylistSourceType.DIRECT_STREAM -> Icons.Default.LiveTv
                                    },
                                    contentDescription = null,
                                    tint = if (isActive) SuritOrange else SuritIceMuted
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                        color = SuritGlacierWhite,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.sourceType.name} • ${item.channelCount} channels",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SuritIceMuted
                                    )
                                }
                                IconButton(onClick = { onDeletePlaylist(item) }) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Remove Playlist",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onImportFile,
                        border = BorderStroke(1.dp, SuritOrange),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = SuritGlacierWhite),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = null,
                            tint = SuritOrange,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Import File", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onAddUrl,
                        border = BorderStroke(1.dp, SuritOrange),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = SuritGlacierWhite),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Link,
                            contentDescription = null,
                            tint = SuritOrange,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Add URL", maxLines = 1)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = SuritOrange, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun PlayerStage(
    controller: MpvEngineController,
    playerState: PlayerUiState,
    activeChannel: IptvChannel?,
    hasMultipleChannels: Boolean,
    isFullscreen: Boolean,
    controlsVisible: Boolean,
    playerFocusRequester: FocusRequester,
    onShowControls: () -> Unit,
    onToggleControls: () -> Unit,
    onInteract: () -> Unit,
    onPreviousChannel: () -> Unit,
    onNextChannel: () -> Unit,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tapInteraction = remember { MutableInteractionSource() }
    val fullscreenBtnFocusRequester = remember { FocusRequester() }
    var playerBoxFocused by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .background(Color(0xFF020814))
            .then(
                if (playerBoxFocused && !isFullscreen) {
                    Modifier.border(2.5.dp, SuritOrange, RoundedCornerShape(4.dp))
                } else {
                    Modifier
                }
            )
            .focusRequester(playerFocusRequester)
            .onFocusChanged { focusState ->
                playerBoxFocused = focusState.isFocused
                if (focusState.isFocused) {
                    onShowControls()
                }
            }
            .onPreviewKeyEvent { keyEvent ->
                val native = keyEvent.nativeKeyEvent
                val isDown = native.action == AndroidKeyEvent.ACTION_DOWN

                if (playerBoxFocused) {
                    when (native.keyCode) {
                        AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                            if (isDown) {
                                onPreviousChannel()
                                onShowControls()
                            }
                            true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (isDown) {
                                onNextChannel()
                                onShowControls()
                            }
                            true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_LEFT,
                        AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (!controlsVisible) {
                                if (isDown) {
                                    onShowControls()
                                }
                                true
                            } else {
                                if (isDown) onInteract()
                                false
                            }
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                        AndroidKeyEvent.KEYCODE_ENTER,
                        AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            if (isDown) {
                                if (!isFullscreen) {
                                    onToggleFullscreen()
                                } else if (!controlsVisible) {
                                    onShowControls()
                                } else {
                                    onToggleFullscreen()
                                }
                            }
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .clickable(
                interactionSource = tapInteraction,
                indication = null,
                onClick = onToggleControls
            )
    ) {
        MpvVideoSurface(
            controller = controller,
            modifier = Modifier.fillMaxSize()
        )

        playerState.errorMessage?.let { err ->
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 20.dp),
                color = SuritNavyBar.copy(alpha = 0.94f),
                border = BorderStroke(1.5.dp, SuritOrange),
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SignalWifiOff,
                            contentDescription = null,
                            tint = SuritOrange,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Channel Unavailable",
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = err,
                        color = SuritIceMuted,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                    if (hasMultipleChannels) {
                        Button(
                            onClick = {
                                onInteract()
                                onNextChannel()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SuritOrange,
                                contentColor = SuritNavyDeep
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Next Channel", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        if (playerState.isBuffering) {
            Surface(
                modifier = Modifier.align(Alignment.Center),
                color = SuritNavyDeep.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, SuritOrange.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp,
                        color = SuritOrange
                    )
                    Text(
                        text = "Buffering stream...",
                        color = SuritGlacierWhite,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible || (!playerState.isPlaying && playerState.errorMessage == null),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                SuritNavyDeep.copy(alpha = 0.88f),
                                Color.Transparent,
                                Color.Transparent,
                                SuritNavyDeep.copy(alpha = 0.92f)
                            )
                        )
                    )
                    .then(
                        if (isFullscreen) Modifier.systemBarsPadding()
                        else Modifier.navigationBarsPadding()
                    )
            ) {
                activeChannel?.let { channel ->
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ChannelLogoBadge(
                            name = channel.name,
                            logoUrl = channel.logoUrl,
                            size = 36.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    color = SuritOrange,
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = "LIVE",
                                        color = SuritNavyDeep,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                                Text(
                                    text = channel.name,
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = channel.group,
                                    color = SuritIceMuted,
                                    style = MaterialTheme.typography.labelSmall
                                )
                                if (playerState.videoResolution.isNotEmpty()) {
                                    Text(
                                        text = "• ${playerState.videoResolution}",
                                        color = SuritOrangeLight,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                if (playerBoxFocused) {
                                    Text(
                                        text = if (isFullscreen) "• ▲▼ Channel • Back Exit" else "• ▲▼ Channel • OK Fullscreen",
                                        color = SuritOrange,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                if (!playerState.isBuffering && playerState.errorMessage == null) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        IconButton(
                            onClick = {
                                onInteract()
                                onPreviousChannel()
                            },
                            modifier = Modifier
                                .size(44.dp)
                                .background(SuritNavyCard.copy(alpha = 0.8f), CircleShape)
                                .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipPrevious,
                                contentDescription = "Previous Channel",
                                tint = Color.White
                            )
                        }

                        IconButton(
                            onClick = {
                                onInteract()
                                controller.togglePlayPause()
                            },
                            modifier = Modifier
                                .size(58.dp)
                                .background(SuritOrange, CircleShape)
                                .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                        ) {
                            Icon(
                                imageVector = if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Play or Pause",
                                tint = SuritNavyDeep,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                onInteract()
                                onNextChannel()
                            },
                            modifier = Modifier
                                .size(44.dp)
                                .background(SuritNavyCard.copy(alpha = 0.8f), CircleShape)
                                .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipNext,
                                contentDescription = "Next Channel",
                                tint = Color.White
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .onPreviewKeyEvent { keyEvent ->
                            val native = keyEvent.nativeKeyEvent
                            if (native.action == AndroidKeyEvent.ACTION_DOWN) {
                                onInteract()
                                if (native.keyCode == AndroidKeyEvent.KEYCODE_DPAD_UP) {
                                    runCatching { playerFocusRequester.requestFocus() }
                                    return@onPreviewKeyEvent true
                                }
                            }
                            false
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            onInteract()
                            controller.togglePlayPause()
                        }) {
                            Icon(
                                imageVector = if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Play or Pause",
                                tint = Color.White
                            )
                        }

                        IconButton(onClick = {
                            onInteract()
                            controller.toggleMute()
                        }) {
                            Icon(
                                imageVector = if (playerState.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "Mute",
                                tint = if (playerState.isMuted) SuritOrange else Color.White
                            )
                        }

                        TextButton(onClick = {
                            onInteract()
                            controller.cycleAudioTrack()
                        }) {
                            Icon(
                                imageVector = Icons.Default.Audiotrack,
                                contentDescription = null,
                                tint = SuritOrange,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Audio", color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }

                        TextButton(onClick = {
                            onInteract()
                            controller.cycleSubtitleTrack()
                        }) {
                            Icon(
                                imageVector = Icons.Default.Subtitles,
                                contentDescription = null,
                                tint = SuritOrange,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Sub", color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            onInteract()
                            controller.cycleAspectMode()
                        }) {
                            Icon(
                                imageVector = Icons.Default.AspectRatio,
                                contentDescription = "Aspect Ratio",
                                tint = SuritOrange,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = playerState.aspectMode.label,
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }

                        IconButton(
                            onClick = {
                                onInteract()
                                onToggleFullscreen()
                            },
                            modifier = Modifier.focusRequester(fullscreenBtnFocusRequester)
                        ) {
                            Icon(
                                imageVector = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                contentDescription = if (isFullscreen) "Show Channel List" else "Fullscreen",
                                tint = SuritOrange
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelBrowserPane(
    uiState: IptvScreenState,
    onSearchChange: (String) -> Unit,
    onSelectGroup: (String) -> Unit,
    onSelectChannel: (IptvChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.background(SuritNavyDeep)) {
        OutlinedTextField(
            value = uiState.searchQuery,
            onValueChange = onSearchChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            placeholder = {
                Text(
                    text = "Search ${uiState.channels.size} channels or category...",
                    color = SuritIceMuted.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = SuritOrange
                )
            },
            trailingIcon = {
                if (uiState.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear search",
                            tint = SuritIceMuted
                        )
                    }
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = SuritNavyBar,
                unfocusedContainerColor = SuritNavyBar,
                focusedBorderColor = SuritOrange,
                unfocusedBorderColor = SuritNavyBorder,
                cursorColor = SuritOrange,
                focusedTextColor = SuritGlacierWhite,
                unfocusedTextColor = SuritGlacierWhite
            ),
            singleLine = true,
            shape = RoundedCornerShape(12.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(uiState.groups) { group ->
                val isSelected = uiState.selectedGroup == group
                val count = uiState.groupCounts[group] ?: 0
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectGroup(group) },
                    shape = RoundedCornerShape(10.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = SuritNavyCard,
                        labelColor = SuritGlacierWhite,
                        selectedContainerColor = SuritOrange,
                        selectedLabelColor = SuritNavyDeep
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = SuritNavyBorder,
                        selectedBorderColor = SuritOrange,
                        borderWidth = 1.dp,
                        selectedBorderWidth = 1.5.dp
                    ),
                    label = {
                        Text(
                            text = if (count > 0) "$group ($count)" else group,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                )
            }
        }

        if (uiState.isLoadingPlaylist) {
            LinearProgressIndicator(
                color = SuritOrange,
                trackColor = SuritNavyCard,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            )
        }

        uiState.playlistError?.let { error ->
            Text(
                text = error,
                color = SuritOrangeLight,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(uiState.filteredChannels, key = { _, ch -> ch.id }) { index, channel ->
                ChannelCardRow(
                    channelNumber = index + 1,
                    channel = channel,
                    isSelected = channel.id == uiState.activeChannel?.id,
                    onClick = { onSelectChannel(channel) }
                )
            }
        }
    }
}

@Composable
private fun ChannelCardRow(
    channelNumber: Int,
    channel: IptvChannel,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    val containerColor = when {
        isFocused -> SuritNavyElevated
        isSelected -> SuritNavyElevated.copy(alpha = 0.85f)
        else -> SuritNavyCard
    }
    val borderColor = when {
        isFocused -> Color.White
        isSelected -> SuritOrange
        else -> SuritNavyBorder
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .border(
                width = if (isFocused || isSelected) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(12.dp)
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = channelNumber.toString().padStart(2, '0'),
            style = MaterialTheme.typography.labelMedium,
            color = if (isSelected || isFocused) SuritOrange else SuritIceMuted,
            fontWeight = FontWeight.Bold
        )

        ChannelLogoBadge(
            name = channel.name,
            logoUrl = channel.logoUrl,
            isSelected = isSelected || isFocused,
            size = 42.dp
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.name,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Surface(
                color = if (isSelected) SuritOrange.copy(alpha = 0.2f) else SuritNavyDeep.copy(alpha = 0.7f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) SuritOrange.copy(alpha = 0.5f) else SuritNavyBorder
                ),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = channel.group,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) SuritOrangeLight else SuritIceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        if (isSelected) {
            Icon(
                imageVector = Icons.Default.PlayCircle,
                contentDescription = "Now Playing",
                tint = SuritOrange
            )
        }
    }
}

@Composable
private fun ChannelLogoBadge(
    name: String,
    logoUrl: String?,
    size: Dp,
    isSelected: Boolean = false
) {
    val cleanLogoUrl = logoUrl?.trim()?.takeIf { it.isNotEmpty() }

    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(9.dp))
            .background(SuritNavyDeep)
            .border(
                width = 1.dp,
                color = if (isSelected) SuritOrange.copy(alpha = 0.7f) else SuritNavyBorder,
                shape = RoundedCornerShape(9.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (cleanLogoUrl != null) {
            SubcomposeAsyncImage(
                model = cleanLogoUrl,
                contentDescription = "$name logo",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp),
                loading = {
                    ChannelInitialsFallback(name)
                },
                error = {
                    ChannelInitialsFallback(name)
                }
            )
        } else {
            ChannelInitialsFallback(name)
        }
    }
}

@Composable
private fun ChannelInitialsFallback(name: String) {
    val initials = remember(name) {
        name.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
            .ifEmpty { "TV" }
    }
    Text(
        text = initials,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.ExtraBold,
        color = SuritOrange,
        maxLines = 1
    )
}

@Composable
private fun AddPlaylistUrlDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var urlInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SuritNavyBar,
        titleContentColor = SuritGlacierWhite,
        textContentColor = SuritGlacierWhite,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Link, contentDescription = null, tint = SuritOrange)
                Text("Load Custom M3U / M3U8", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                label = { Text("Playlist or Stream URL", color = SuritIceMuted) },
                placeholder = { Text("https://example.com/playlist.m3u", color = SuritIceMuted.copy(alpha = 0.6f)) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = SuritNavyDeep,
                    unfocusedContainerColor = SuritNavyDeep,
                    focusedBorderColor = SuritOrange,
                    unfocusedBorderColor = SuritNavyBorder,
                    cursorColor = SuritOrange,
                    focusedTextColor = SuritGlacierWhite,
                    unfocusedTextColor = SuritGlacierWhite
                ),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(urlInput) },
                enabled = urlInput.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SuritOrange,
                    contentColor = SuritNavyDeep
                )
            ) {
                Text("Load & Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SuritIceMuted)
            }
        }
    )
}
