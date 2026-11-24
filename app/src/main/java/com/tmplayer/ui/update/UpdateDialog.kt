package com.tmplayer.ui.update

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text as M3Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tmplayer.data.FormFactor
import com.tmplayer.data.MeteredPolicy
import com.tmplayer.data.NetworkMonitor
import com.tmplayer.data.OfflineDownloads
import com.tmplayer.data.FolderExport
import com.tmplayer.data.Release
import com.tmplayer.data.SelfInstaller
import com.tmplayer.data.SettingsStore
import com.tmplayer.data.UPDATE_WAITS_FOR_WIFI
import com.tmplayer.data.UpdateState
import com.tmplayer.data.UpdateWords
import com.tmplayer.data.Updates
import com.tmplayer.data.canInstall
import com.tmplayer.data.downloadAndInstall
import com.tmplayer.data.points
import com.tmplayer.data.release
import com.tmplayer.data.unknownSourcesIntent
import com.tmplayer.data.workPausedByInstall
import com.tmplayer.data.updateScheduler
import com.tmplayer.i18n.L
import com.tmplayer.i18n.Translator
import com.tmplayer.platform.Background
import com.tmplayer.ui.components.FloatingWindow
import com.tmplayer.ui.components.PhonePad
import com.tmplayer.ui.components.UpdateCardProgress
import com.tmplayer.ui.components.isTouch
import com.tmplayer.ui.i18n.LocalStrings
import com.tmplayer.ui.theme.Tone
import com.tmplayer.ui.theme.floatingSurface
import kotlinx.coroutines.launch

/**
 * The update popup: "TMPlayer 1.20.0 is out", what is new, how it installs, and *Download and Install*,
 * *Remind me later* and *Skip this version*. Then the download, and then the install: on Android
 * 12 and later in a session the popup stays up for, saying it is installing (and without Android's
 * question where it allows that, SelfInstaller); before that the system installer's screen takes
 * over.
 *
 * Shaped like an iOS system alert, the same lineage as the rest of the app's Apple styling: a
 * narrow frosted card, the title and the news centred, a thin progress bar under the message,
 * and full-width actions stacked under hairline rules instead of a row of buttons. The
 * television gets the wider version of the same card, with the remote's focus on the first
 * action of each step, and the download keeps going behind it when the viewer hides it.
 *
 * The side bar item, the popup that opens by itself once per version and Settings all show this
 * same dialog, because [Updates] holds the state and this is only a window onto it. It also answers
 * Settings' "Check for updates" while the check runs and when there turns out to be nothing new.
 * It closes itself once the system installer's screen is up, since what happens next is the
 * system's business.
 */
@Composable
fun UpdateDialog(onDismiss: () -> Unit) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by Updates.state.collectAsStateWithLifecycle()
    val settings = remember { SettingsStore(context) }
    val scheduler = remember { updateScheduler(context) }
    val storedWifiOnly by settings.wifiOnlyDownloads.collectAsStateWithLifecycle(initialValue = false)
    val wifiOnly = MeteredPolicy.wifiOnlyInForce(storedWifiOnly, FormFactor.isTv(context))
    val metered by NetworkMonitor.metered.collectAsStateWithLifecycle()
    val confirm = remember { FocusRequester() }
    val touch = isTouch()

    // The device has to be told, once, that installs from TMPlayer are allowed. Android will not
    // take that answer from in here, so the viewer is sent to the switch and comes back with Back.
    // Read again each time the app comes back to the front: nothing else redraws the dialog on
    // return, and a stale answer would send the viewer back to a switch already turned on.
    var allowed by remember { mutableStateOf(Updates.canInstall(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = Updates.canInstall(context)
        onPauseOrDispose { }
    }
    // Whether Update now installs without Android's question here, as far as the installed app
    // says; read again when the install permission may have changed.
    var silent by remember { mutableStateOf(false) }
    LaunchedEffect(allowed) { silent = runCatching { SelfInstaller.canUpdateSilently(context) }.getOrDefault(false) }
    // Some television builds have no screen for that switch at all: there the download goes ahead
    // and the installer shows its own prompt with a way in, instead of a button that opens nothing.
    val settingsAvailable = remember { canOpenUnknownSources(context) }
    // Downloads and a save to a folder pause for the install, which ends the process: said before
    // Download and Install is pressed. Collected so the line follows them.
    val downloads by OfflineDownloads.active.collectAsStateWithLifecycle()
    val export by FolderExport.state.collectAsStateWithLifecycle()
    val pausesWork = remember(downloads, export) { Updates.workPausedByInstall() }
    val release = state.release
    val offer = release?.let {
        Offer(
            release = it,
            skipped = (state as? UpdateState.Available)?.skipped == true,
            sizeBytes = Updates.apkFor(it)?.size ?: 0L,
            allowed = allowed,
            settingsAvailable = settingsAvailable,
            waitsForWifi = metered && wifiOnly,
            onMobileData = metered && !wifiOnly,
            silent = silent,
            pausesWork = pausesWork,
        )
    }

    val primary: () -> Unit = {
        when {
            // A second press while it runs does nothing: one download, one install.
            state.busy() -> Unit
            offer != null && !allowed -> {
                // The switch, where this device has one. Where it has none, or the switch does
                // not open, the download goes ahead anyway and the installer asks in its own way.
                val opened = if (offer.settingsAvailable) {
                    runCatching { context.startActivity(Updates.unknownSourcesIntent(context)) }.isSuccess
                } else {
                    false
                }
                if (!opened) Background.scope.launch { Updates.downloadAndInstall(context, offer.release) }
            }
            // Outlives the dialog: Back on a remote closes it, and the download carries on, with
            // the rail item there to reopen it. The install after it too.
            offer != null -> Background.scope.launch { Updates.downloadAndInstall(context, offer.release) }
            else -> scope.launch { scheduler.checkNow() }
        }
    }
    // On the process's scope rather than this dialog's: closing the dialog would cancel the write.
    val later: () -> Unit = {
        Background.scope.launch { scheduler.remindLater() }
        onDismiss()
    }
    val skip: () -> Unit = {
        release?.let { Background.scope.launch { scheduler.skip(it.version) } }
        onDismiss()
    }

    // The release page is where a failed install is finished by hand, and where the whole of the
    // notes live. A phone opens it in the browser; a TV, which has none, shows it as a QR code.
    var qrUrl by remember { mutableStateOf<String?>(null) }
    val releasePage: () -> Unit = {
        val url = releasePageUrl(release)
        if (!openLink(context, url)) qrUrl = url
    }
    // Offered where the popup has nothing else to do: after a failure, and when there is no update.
    val showReleasePage = state is UpdateState.Failed || state is UpdateState.Idle
    qrUrl?.let { ReleasePageQrDialog(it, onClose = { qrUrl = null }) }

    // Handing over to the installer is the end of this dialog's job.
    LaunchedEffect(state) {
        if (state is UpdateState.Ready) onDismiss()
    }

    if (touch) {
        TouchUpdateDialog(state, offer, primary, later, skip, onDismiss, releasePage.takeIf { showReleasePage })
        return
    }

    FloatingWindow(onDismiss = onDismiss, ignoreRelease = true) {
        UpdateAlert(
            title = title(state, offer),
            installed = offer?.let { UpdateWords.youHave(Updates.installedVersion) },
            points = offer?.release?.points.orEmpty(),
            status = status(state, offer, device = "TV"),
            statusIsError = state is UpdateState.Failed,
            progress = cardProgress(state),
            tv = true,
            notesMax = NOTES_MAX_HEIGHT,
            modifier = Modifier.width(min(maxWidth - PhonePad.Side * 2, TV_ALERT_WIDTH)).padding(vertical = 24.dp),
        ) {
            // Keyed on the state's kind, so each new set of actions comes in with focus on its
            // first one rather than leaving focus on an action that has just gone away.
            key(state::class) {
                when {
                    state.busy() -> {
                        AlertAction(
                            label = s.commonHide,
                            emphasised = false,
                            tv = true,
                            onClick = onDismiss,
                            modifier = Modifier.focusRequester(confirm),
                        )
                    }
                    offer != null -> {
                        AlertAction(
                            label = primaryLabel(state, offer),
                            emphasised = true,
                            tv = true,
                            enabled = !offer.allowed || !offer.waitsForWifi,
                            onClick = primary,
                            modifier = Modifier.focusRequester(confirm),
                        )
                        if (showReleasePage) {
                            AlertRule()
                            AlertAction(label = RELEASE_PAGE, emphasised = false, tv = true, onClick = releasePage)
                        }
                        AlertRule()
                        AlertAction(label = UpdateWords.LATER, emphasised = false, tv = true, onClick = later)
                        AlertRule()
                        AlertAction(label = UpdateWords.SKIP, emphasised = false, tv = true, onClick = skip)
                    }
                    // The button names the check while it runs, not just the body: the button
                    // is what the remote is pointed at, so a slow answer must show there.
                    else -> {
                        val checking = state is UpdateState.Checking
                        AlertAction(
                            label = if (checking) s.updateChecking else s.updateCheckAgain,
                            emphasised = true,
                            tv = true,
                            enabled = !checking,
                            onClick = primary,
                            modifier = Modifier.focusRequester(confirm),
                        )
                        if (showReleasePage) {
                            AlertRule()
                            AlertAction(label = RELEASE_PAGE, emphasised = false, tv = true, onClick = releasePage)
                        }
                        AlertRule()
                        AlertAction(label = s.commonClose, emphasised = false, tv = true, onClick = onDismiss)
                    }
                }
            }
        }
    }

    // A remote needs a starting point, and the first action is the one the popup is for. The set
    // of actions changes with the state (Download and Install gives way to Hide while it runs),
    // so focus is asked again on each change, onto whatever the first action is now.
    LaunchedEffect(state::class) {
        runCatching { confirm.requestFocus() }
    }
}

/** A release on offer, with what this device makes of it. */
internal class Offer(
    val release: Release,
    val skipped: Boolean,
    val sizeBytes: Long,
    val allowed: Boolean,
    /** This device has the screen where installs from TMPlayer are allowed. */
    val settingsAvailable: Boolean,
    val waitsForWifi: Boolean,
    val onMobileData: Boolean,
    /** Android 12 and later will install it without asking. */
    val silent: Boolean,
    /** Downloads or a save to a folder are running, which the install pauses. */
    val pausesWork: Boolean,
)

/** A download or an install under way, when the popup offers no buttons. */
private fun UpdateState.busy(): Boolean = this is UpdateState.Downloading || this is UpdateState.Installing

/** The button that opens the release page, or on a TV shows it as a QR code. */
private val RELEASE_PAGE: String get() = L.updateReleasePage

/** The phone alert's width, iOS alert metrics: a narrow card, 14pt corners, 44pt rows. */
private val ALERT_WIDTH = 270.dp

/** The television's wider version of the same card. */
private val TV_ALERT_WIDTH = 512.dp

private val ALERT_CORNER = 14.dp
private val ACTION_HEIGHT = 44.dp
private val TV_ACTION_HEIGHT = 48.dp

/** How much of the card's height the release notes are allowed to fill before scrolling. */
private val NOTES_MAX_HEIGHT = 220.dp

/** The same, on a phone held on its side, where the actions must stay in sight. */
private val SHORT_NOTES_MAX = 120.dp

/** The thin download bar under the message. */
private val BAR_HEIGHT = 4.dp

/**
 * The phone's version: the same card in a dialog of its own. Tapping outside closes it, except
 * while the download runs, when Close or Back hides it and the download carries on.
 */
@Composable
internal fun TouchUpdateDialog(
    state: UpdateState,
    offer: Offer?,
    onPrimary: () -> Unit,
    onLater: () -> Unit,
    onSkip: () -> Unit,
    onDismiss: () -> Unit,
    onReleasePage: (() -> Unit)?,
) {
    val s = LocalStrings.current
    val downloading = state.busy()
    // A phone on its side has too little height to stack it all.
    val short = LocalConfiguration.current.screenHeightDp < SHORT_SCREEN
    Dialog(
        // Back and Close always work: the download carries on without the dialog (it runs on the
        // process's scope, as on a television), so a viewer is never held in front of a bar that
        // has no way out. Only a stray tap outside is ignored while it runs.
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = !downloading),
    ) {
        UpdateAlert(
            title = title(state, offer),
            installed = offer?.let { UpdateWords.youHave(Updates.installedVersion) },
            points = offer?.release?.points.orEmpty(),
            status = status(state, offer, device = "phone"),
            statusIsError = state is UpdateState.Failed,
            progress = cardProgress(state),
            tv = false,
            notesMax = if (short) SHORT_NOTES_MAX else NOTES_MAX_HEIGHT,
            modifier = Modifier.systemBarsPadding().padding(horizontal = 20.dp, vertical = 24.dp).width(ALERT_WIDTH),
        ) {
            key(state::class) {
                when {
                    downloading -> {
                        AlertAction(label = s.commonHide, emphasised = false, tv = false, onClick = onDismiss)
                    }
                    offer != null -> {
                        AlertAction(
                            label = primaryLabel(state, offer),
                            emphasised = true,
                            tv = false,
                            enabled = !offer.allowed || !offer.waitsForWifi,
                            onClick = onPrimary,
                        )
                        if (onReleasePage != null) {
                            AlertRule()
                            AlertAction(label = RELEASE_PAGE, emphasised = false, tv = false, onClick = onReleasePage)
                        }
                        AlertRule()
                        AlertAction(label = UpdateWords.LATER, emphasised = false, tv = false, onClick = onLater)
                        AlertRule()
                        AlertAction(label = UpdateWords.SKIP, emphasised = false, tv = false, onClick = onSkip)
                    }
                    else -> {
                        val checking = state is UpdateState.Checking
                        AlertAction(
                            label = if (checking) s.updateChecking else s.updateCheckAgain,
                            emphasised = true,
                            tv = false,
                            enabled = !checking,
                            onClick = onPrimary,
                        )
                        if (onReleasePage != null) {
                            AlertRule()
                            AlertAction(label = RELEASE_PAGE, emphasised = false, tv = false, onClick = onReleasePage)
                        }
                        AlertRule()
                        AlertAction(label = s.commonClose, emphasised = false, tv = false, onClick = onDismiss)
                    }
                }
            }
        }
    }
}

/** Below this height (dp) the phone's notes shrink so the actions stay in sight. */
private const val SHORT_SCREEN = 520

/**
 * The alert itself: the title and the news centred, a thin progress bar under the message, the
 * release notes, then the actions stacked under hairline rules. The same card on the phone and
 * the television, at their own width and type sizes.
 */
@Composable
private fun UpdateAlert(
    title: String,
    installed: String?,
    points: List<String>,
    status: String?,
    statusIsError: Boolean,
    progress: UpdateCardProgress,
    tv: Boolean,
    notesMax: Dp,
    modifier: Modifier = Modifier,
    actions: @Composable ColumnScope.() -> Unit,
) {
    val type = MaterialTheme.typography
    Column(modifier.floatingSurface(shape = RoundedCornerShape(ALERT_CORNER))) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 19.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            M3Text(
                title,
                style = if (tv) type.headlineSmall else type.titleLarge.copy(fontSize = 17.sp),
                fontWeight = FontWeight.SemiBold,
                color = Tone.text,
                textAlign = TextAlign.Center,
            )
            if (!installed.isNullOrBlank()) {
                M3Text(
                    installed,
                    modifier = Modifier.padding(top = 4.dp),
                    style = if (tv) type.bodyLarge else type.bodyMedium,
                    color = Tone.muted,
                    textAlign = TextAlign.Center,
                )
            }
            if (!status.isNullOrBlank()) {
                M3Text(
                    status,
                    modifier = Modifier.padding(top = 4.dp),
                    style = if (tv) type.bodyLarge else type.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                    color = if (statusIsError) Tone.danger else Tone.text,
                    textAlign = TextAlign.Center,
                )
            }
            // The download's progress, drawn as a thin bar, the same weight as the hairline
            // rules, so it reads as part of the card rather than a widget bolted onto it.
            if (progress != UpdateCardProgress.None) {
                Spacer(Modifier.height(12.dp))
                when (progress) {
                    UpdateCardProgress.Unknown -> LinearProgressIndicator(
                        Modifier.fillMaxWidth().height(BAR_HEIGHT).clip(CircleShape),
                        color = Tone.accent,
                        trackColor = Tone.track,
                        gapSize = 0.dp,
                    )
                    is UpdateCardProgress.Part -> LinearProgressIndicator(
                        progress = { progress.fraction.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(BAR_HEIGHT).clip(CircleShape),
                        color = Tone.accent,
                        trackColor = Tone.track,
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                    )
                    UpdateCardProgress.None -> Unit
                }
            }
            if (points.isNotEmpty()) {
                AlertRule(modifier = Modifier.padding(top = 12.dp))
                M3Text(
                    L.settingsWhatsNew,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    style = if (tv) type.titleMedium else type.titleSmall.copy(fontSize = 12.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = Tone.muted,
                    textAlign = TextAlign.Start,
                )
                if (tv) {
                    // A remote has no wheel: the notes read as plain lines, cut at eight, rather
                    // than a list to scroll through before the actions.
                    M3Text(
                        points.joinToString("\n") { "• $it" },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        style = type.bodyLarge,
                        color = Tone.text.copy(alpha = 0.86f),
                        maxLines = 8,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Box(Modifier.padding(top = 4.dp).heightIn(max = notesMax).verticalScroll(rememberScrollState())) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            points.forEach { point -> BulletPoint(point) }
                        }
                    }
                }
            }
        }
        AlertRule()
        actions()
    }
}

/** One point of the release notes, as a bullet row. */
@Composable
private fun BulletPoint(point: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier.padding(top = 6.dp).size(6.dp).clip(CircleShape).background(Tone.accent),
        )
        Spacer(Modifier.width(10.dp))
        M3Text(
            point,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
            color = Tone.text.copy(alpha = 0.86f),
        )
    }
}

/**
 * Full-bleed action row. Tinted rather than filled, so the actions read as equals in weight and
 * only the font differentiates the default one. A focused row on a television takes an accent
 * wash, so the remote always has somewhere visible to be.
 */
@Composable
private fun AlertAction(
    label: String,
    emphasised: Boolean,
    tv: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier
            .fillMaxWidth()
            .height(if (tv) TV_ACTION_HEIGHT else ACTION_HEIGHT)
            .background(
                when {
                    focused -> Tone.accent.copy(alpha = 0.16f)
                    pressed -> Tone.text.copy(alpha = 0.09f)
                    else -> Color.Transparent
                },
            )
            .border(
                width = if (focused) 1.dp else 0.dp,
                color = if (focused) Tone.accent else Color.Transparent,
                shape = RoundedCornerShape(8.dp),
            )
            .clickable(
                enabled = enabled,
                indication = null,
                interactionSource = interaction,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        M3Text(
            label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = if (tv) 20.sp else 17.sp,
                fontWeight = if (emphasised) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = Tone.accent.copy(alpha = if (enabled) 1f else 0.4f),
            textAlign = TextAlign.Center,
        )
    }
}

/** Hairline separator, 1dp reads as a bar at this scale. */
@Composable
private fun AlertRule(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(Tone.text.copy(alpha = 0.14f)),
    )
}

/** Whether this device has the screen where installs from TMPlayer are allowed. */
private fun canOpenUnknownSources(context: Context): Boolean {
    val intent = Updates.unknownSourcesIntent(context)
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
            ).isNotEmpty()
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
        }
    }.getOrDefault(true)
}

private fun cardProgress(state: UpdateState): UpdateCardProgress = when (state) {
    is UpdateState.Downloading -> state.fraction?.let(UpdateCardProgress::Part) ?: UpdateCardProgress.Unknown
    is UpdateState.Installing -> UpdateCardProgress.Unknown
    else -> UpdateCardProgress.None
}

private fun title(state: UpdateState, offer: Offer?): String = when {
    offer != null -> UpdateWords.title(offer.release, offer.skipped)
    state is UpdateState.Idle -> L.updateUpToDate
    else -> L.updateCheckingForUpdates
}

private fun primaryLabel(state: UpdateState, offer: Offer): String = when {
    !offer.allowed -> if (offer.settingsAvailable) L.updateOpenSetting else L.updateDownloadAndInstall
    state is UpdateState.Failed -> UpdateWords.TRY_AGAIN
    offer.onMobileData && offer.sizeBytes > 0 ->
        L.updateNowOnMobileData(action = L.updateDownloadAndInstall, size = Translator.messages.formatter.bytes(offer.sizeBytes))
    else -> L.updateDownloadAndInstall
}

/**
 * The line under What's new: a failure, the answer to a check, or how the update reaches this
 * device. The release's own notes are the card's list, not part of this.
 *
 * @param device what to call the machine this is running on, which the install notice names.
 */
private fun status(state: UpdateState, offer: Offer?, device: String): String {
    if (state is UpdateState.Failed) return state.message
    if (offer == null) {
        return if (state is UpdateState.Checking) {
            L.updateAskingGithub
        } else {
            L.updateNewest(version = Updates.installedVersion, page = Updates.RELEASES_PAGE)
        }
    }
    val size = Translator.messages.formatter.bytes(offer.sizeBytes)
    val line = when {
        state is UpdateState.Downloading -> {
            val percent = state.fraction?.let { Translator.messages.formatter.percent(it.toDouble()) }
            when {
                offer.sizeBytes > 0 && percent != null -> L.updateDownloadingSizePercent(size, percent)
                offer.sizeBytes > 0 -> L.updateDownloadingSize(size)
                percent != null -> L.updateDownloadingPercent(percent)
                else -> L.updateDownloadingPlain
            }
        }
        state is UpdateState.Installing -> return L.updateInstallingRestart
        !offer.allowed && device.equals("tv", ignoreCase = true) -> L.updateBlockedTv
        !offer.allowed -> L.updateBlockedPhone
        offer.waitsForWifi -> UPDATE_WAITS_FOR_WIFI
        offer.silent -> L.updateSizeAndRestart(size = size)
        else -> L.updateSizeAndConfirm(size = size)
    }
    return if (offer.pausesWork) "$line ${L.updatePausesDownloads}" else line
}
