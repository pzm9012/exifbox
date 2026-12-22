package com.fmyron.exifbox.app

import com.fmyron.exifbox.i18n.LocalAppStrings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.domain.PhotoPickerMode
import com.fmyron.exifbox.domain.SaveMode
import com.fmyron.exifbox.domain.SaveModePreference
import com.fmyron.exifbox.domain.BackgroundTaskGuard
import com.fmyron.exifbox.domain.HistoryStore
import com.fmyron.exifbox.domain.NoOpBackgroundTaskGuard
import com.fmyron.exifbox.domain.PlatformExifRepository
import com.fmyron.exifbox.domain.PlatformGallerySource
import com.fmyron.exifbox.domain.SharedImportEvent
import com.fmyron.exifbox.ui.about.AboutScreen
import com.fmyron.exifbox.ui.about.LicensesScreen
import com.fmyron.exifbox.ui.picker.GalleryFirstPage
import com.fmyron.exifbox.ui.picker.loadGalleryFirstPage
import com.fmyron.exifbox.ui.theme.AppToast
import com.fmyron.exifbox.ui.theme.ExifBoxTheme
import com.fmyron.exifbox.ui.clone.CloneExifScreen
import com.fmyron.exifbox.ui.components.LocalEnableTopBarBlur
import com.fmyron.exifbox.ui.history.HistoryScreen
import com.fmyron.exifbox.ui.home.HomeScreen
import com.fmyron.exifbox.ui.picker.GalleryPickerScreen
import com.fmyron.exifbox.ui.rawtags.RawTagsScreen
import com.fmyron.exifbox.ui.settings.AppearanceConfig
import com.fmyron.exifbox.ui.settings.AppearanceOptions
import com.fmyron.exifbox.ui.settings.MediaManagementOptions
import com.fmyron.exifbox.ui.settings.PhotoPickerOptions
import com.fmyron.exifbox.ui.settings.SaveModePreferenceOptions
import com.fmyron.exifbox.ui.settings.SettingsScreen
import com.fmyron.exifbox.ui.sheets.DiscardChangesDialog
import com.fmyron.exifbox.ui.sheets.WelcomeDialog
import com.fmyron.exifbox.ui.sheets.LocationEditDialog
import com.fmyron.exifbox.ui.sheets.PrivacyCleanDialog
import com.fmyron.exifbox.ui.sheets.SaveModeBottomSheet
import com.fmyron.exifbox.ui.sheets.TextMetadataEditDialog
import com.fmyron.exifbox.ui.sheets.TimeEditBottomSheet
import com.fmyron.exifbox.ui.viewer.PhotoViewerScreen
import com.fmyron.exifbox.ui.workbench.PhotoEditorScreen
import com.fmyron.exifbox.ui.workbench.PlatformPhotoPicker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.nav.gesture.PredictiveBackHandler

@Serializable
sealed interface EditorRoute : NavKey {
    @Serializable
    data object Workbench : EditorRoute

    @Serializable
    data object PhotoEditor : EditorRoute

    @Serializable
    data object PhotoViewer : EditorRoute

    @Serializable
    data object GalleryPicker : EditorRoute

    @Serializable
    data object RawTags : EditorRoute

    @Serializable
    data object CloneExif : EditorRoute

    @Serializable
    data object History : EditorRoute

    @Serializable
    data object Settings : EditorRoute

    @Serializable
    data object About : EditorRoute

    @Serializable
    data object Licenses : EditorRoute
}

@Composable
fun ExifEditorApp(
    repository: PlatformExifRepository,
    photoPicker: PlatformPhotoPicker? = null,
    gallerySource: PlatformGallerySource? = null,
    historyStore: HistoryStore? = null,
    backgroundTaskGuard: BackgroundTaskGuard = NoOpBackgroundTaskGuard,
    sharedImportEvent: SharedImportEvent? = null,
    /**
     * 分享文件真正加载结束（成功或全部失败）后的回调：
     * Android 用它清空事件源，iOS 用它把文件名写进持久化去重名单（入队不算消费）。
     */
    onSharedImportHandled: (List<com.fmyron.exifbox.domain.PhotoAssetRef>) -> Unit = {},
    photoPickerOptions: PhotoPickerOptions? = null,
    mediaManagementOptions: MediaManagementOptions? = null,
    saveModePreferenceOptions: SaveModePreferenceOptions? = null,
    appearanceOptions: AppearanceOptions? = null,
    onShowToast: ((String) -> Unit)? = null,
    showWelcomeDialog: Boolean = false,
    onDismissWelcomeDialog: () -> Unit = {},
    appVersion: String,
) {
    var appearance by remember(appearanceOptions?.config) {
        mutableStateOf(appearanceOptions?.config ?: AppearanceConfig())
    }
    // 会话状态必须放在主题分派之外：ExifBoxTheme 内部是 Miuix / Material / COUI 三个互斥分支，
    // 这些 remember 若留在它的 content 里，从编辑页切引擎会把草稿、撤销历史与导航栈一起销毁，
    // 而且不会经过「放弃修改」确认。切主题只该重建 UI，不该重开会话。
    val scope = rememberCoroutineScope()
    val backStack = rememberNavBackStack<EditorRoute>(EditorRoute.Workbench)
    var viewerAssets by remember { mutableStateOf<List<com.fmyron.exifbox.domain.PhotoAssetRef>>(emptyList()) }
    var viewerInitialPage by remember { mutableStateOf(0) }
    val inAppToastMessage = remember { mutableStateOf<String?>(null) }
    val inAppToastSequence = remember { mutableStateOf(0) }
    LaunchedEffect(inAppToastSequence.value) {
        if (inAppToastMessage.value != null) {
            delay(2200L)
            inAppToastMessage.value = null
        }
    }
    // 宿主回调可能随重组更新，控制器只创建一次，需经 State 读取最新值；未提供宿主 Toast 时复用应用内 AppToast
    val onShowToastState = rememberUpdatedState(onShowToast)
    val controller = remember(repository, scope, historyStore, backgroundTaskGuard) {
        ExifEditorController(
            repository = repository,
            scope = scope,
            initialPickerMode = photoPickerOptions?.mode ?: PhotoPickerMode.APPLICATION,
            initialSaveModePreference = saveModePreferenceOptions?.preference ?: SaveModePreference.ASK_EVERY_TIME,
            historyStore = historyStore,
            backgroundTaskGuard = backgroundTaskGuard,
            onShowToast = { message ->
                val hostToast = onShowToastState.value
                if (hostToast != null) {
                    hostToast(message)
                } else {
                    inAppToastMessage.value = message
                    inAppToastSequence.value += 1
                }
            },
        )
    }

    // 进内置选择器前预取首屏：点「选择照片」时就开始查，页面挂载后直接 await 这次结果，
    // 不再发第二次查询。
    var galleryPrefetch by remember { mutableStateOf<Deferred<GalleryFirstPage?>?>(null) }
    fun prefetchGallery() {
        val source = gallerySource ?: return
        // 每次都取消上一次再重新发起：选图页只在其 LaunchedEffect 里消费一次，
        // 若用户点了「选择照片」又立刻返回，那次 Deferred 不会被消费；
        // 用 `!= null` 拦截会让它永久驻留，下次进相册复用过期快照（新照片刷不出来）。
        galleryPrefetch?.cancel()
        galleryPrefetch = scope.async {
            val granted = try {
                source.hasReadPermission()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                false
            }
            if (!granted) return@async null
            // 查询口径与选图页共用 loadGalleryFirstPage：照片失败放弃预取，文件夹失败退化为空清单
            try {
                loadGalleryFirstPage(source)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                null
            }
        }
    }

    // 进程被杀 / 配置变更重建时，rememberSaveable 会恢复导航栈，但控制器与选区不可恢复：
    // 恢复出来的编辑类路由没有照片会变成空白页，这里直接退回首页（分享导入随后会自己再进编辑页）
    LaunchedEffect(Unit) {
        val sessionRoutes = setOf(
            EditorRoute.PhotoEditor,
            EditorRoute.RawTags,
            EditorRoute.CloneExif,
            EditorRoute.GalleryPicker,
            EditorRoute.PhotoViewer,
        )
        if (controller.state.selectedBundles.isEmpty()) {
            while (backStack.size > 1 && backStack.last() in sessionRoutes) {
                backStack.removeLastOrNull()
            }
        }
    }

    LaunchedEffect(photoPickerOptions?.mode) {
        controller.syncPickerMode(photoPickerOptions?.mode)
    }

    LaunchedEffect(saveModePreferenceOptions?.preference) {
        controller.syncSaveModePreference(saveModePreferenceOptions?.preference)
    }

    // 导航动作与分享事件消费都必须留在主题分派之外：ExifBoxTheme 是三个互斥分支，切换引擎/明暗会把
    // content() 整棵子树搬到另一棵上，主题内的 LaunchedEffect 会跟着重跑（LEARNINGS G19）。
    // 放在这里之后，切主题只是重建 UI，不会再触发一次「导入 → 打开编辑页」。
    fun popToRoot() {
        while (backStack.size > 1) {
            backStack.removeLastOrNull()
        }
    }

    fun popOne() {
        if (backStack.size > 1) {
            backStack.removeLastOrNull()
        }
    }

    fun pushUnique(route: EditorRoute) {
        if (backStack.lastOrNull() != route) {
            backStack.add(route)
        }
    }

    fun showPhotoEditor() {
        if (backStack.lastOrNull() == EditorRoute.PhotoEditor) return
        controller.dismissDiscardDialog()
        popToRoot()
        backStack.add(EditorRoute.PhotoEditor)
    }

    fun popCloneExifIfTop() {
        if (backStack.lastOrNull() == EditorRoute.CloneExif) {
            popOne()
        }
    }

    fun handleBack() {
        when {
            backStack.lastOrNull() == EditorRoute.PhotoEditor -> {
                controller.requestExitEditor(onNavigateHome = ::popToRoot)
            }
            backStack.lastOrNull() == EditorRoute.CloneExif && controller.state.isProcessing -> {
                // 克隆写入期间禁止系统返回，避免中途退场导致回调误弹编辑页
            }
            backStack.lastOrNull() == EditorRoute.GalleryPicker -> {
                if (!controller.state.isProcessing) {
                    controller.cancelGallerySelection()
                    popOne()
                }
            }
            else -> popOne()
        }
    }

    // 分享事件只消费一次：Android 的事件源是常驻的 mutableState，加载结束后清空（见 MainActivity）；
    // iOS 的 Channel 天然只能取一次，但「取到」不等于「加载完」——必须等加载结算后再 ACK，
    // 否则进程在加载前退出会让文件被标记却从未打开（见 IosSharedImportBridge.acknowledgeHandled）。
    LaunchedEffect(sharedImportEvent?.eventId) {
        val event = sharedImportEvent ?: return@LaunchedEffect
        controller.handleSharedImport(
            assets = event.assets,
            onResetToRoot = ::popToRoot,
            onLoaded = ::showPhotoEditor,
            eventId = event.eventId,
            onHandled = onSharedImportHandled,
        )
    }

    ExifBoxTheme(appearance = appearance) {
        val state = controller.state

        // 所有选图入口共用的「先预取再进相册页」跳转，避免四处重复同一份 lambda
        val openGalleryRoute: () -> Unit = {
            prefetchGallery()
            pushUnique(EditorRoute.GalleryPicker)
        }

        val appStrings = remember(com.fmyron.exifbox.i18n.AppStringsProvider.languageOverride) { com.fmyron.exifbox.i18n.appStrings() }
        CompositionLocalProvider(
            LocalAppStrings provides appStrings,
            LocalEnableTopBarBlur provides appearance.enableBlur,
        ) {
            // 导航框架仍由 miuix-nav 提供（COUI / Material 都没有 nav 模块），转场按主题分派：
            // ThemeTransitions.kt 里 COUI 是横向滑入、Material 是 fade-through，
            // 其余风格沿用 miuix-nav 默认；圆角也在这里按几何选集合。
            NavDisplay(
                backStack = backStack,
                onBack = ::handleBack,
                transition = rememberThemeRouteTransition(),
                effects = rememberThemeNavEffects(),
            ) {
                entry<EditorRoute.Workbench> {
                    HomeScreen(
                        onPickPhotos = {
                            controller.openPhotoPicker(
                                append = false,
                                photoPicker = photoPicker,
                                hasGallerySource = gallerySource != null,
                                onOpenGallery = openGalleryRoute,
                                onLoaded = ::showPhotoEditor,
                            )
                        },
                        onOpenHistory = { pushUnique(EditorRoute.History) },
                        onOpenSettings = { pushUnique(EditorRoute.Settings) },
                    )
                }

                entry<EditorRoute.PhotoEditor> {
                    // 有未保存修改或正在保存时强制拦截预测性返回，避免 NavDisplay 先行退场导致取消放弃后无法回到编辑页。
                    PredictiveBackGuard(
                        enabled = backStack.lastOrNull() == EditorRoute.PhotoEditor &&
                            (!appearance.enablePredictiveBack || state.hasPendingChanges || state.isProcessing),
                        onBack = ::handleBack,
                    ) {
                        PhotoEditorScreen(
                            state = state,
                            onBack = { controller.requestExitEditor(onNavigateHome = ::popToRoot) },
                            onUndo = controller::undo,
                            onRedo = controller::redo,
                            onAddPhotos = {
                                controller.openPhotoPicker(
                                    append = true,
                                    photoPicker = photoPicker,
                                    hasGallerySource = gallerySource != null,
                                    onOpenGallery = openGalleryRoute,
                                    onLoaded = ::showPhotoEditor,
                                )
                            },
                            onSave = controller::openSaveSheet,
                            onOpenTimeSheet = controller::openTimeSheet,
                            onToggleSyncAllTimes = controller::toggleSyncAllTimes,
                            supportsFileRename = repository.supportsInPlaceExifEdit,
                            supportsOpenWithOtherApp = photoPicker?.supportsOpenWithOtherApp == true,
                            onToggleRenameToShootingTime = controller::toggleRenameToShootingTime,
                            onOpenLocationDialog = controller::openLocationDialog,
                            onClearLocation = controller::clearLocation,
                            onOpenArtistDialog = controller::openArtistDialog,
                            onOpenSoftwareDialog = controller::openSoftwareDialog,
                            onOpenRawTags = { pushUnique(EditorRoute.RawTags) },
                            onOpenPrivacySheet = controller::openPrivacySheet,
                            onOpenPhotoViewer = {
                                viewerAssets = state.selectedBundles.map { it.asset }
                                viewerInitialPage = 0
                                pushUnique(EditorRoute.PhotoViewer)
                            },
                            onOpenCloneExif = {
                                controller.openCloneExif()
                                pushUnique(EditorRoute.CloneExif)
                            },
                            onOpenWithOtherApp = {
                                state.primaryBundle?.asset?.let { asset ->
                                    photoPicker?.openWithOtherApp(asset)
                                }
                            },
                            onRequestExportStaticPhoto = controller::exportStaticPhoto,
                            onOpenSettings = { pushUnique(EditorRoute.Settings) },
                        )
                    }
                }

                entry<EditorRoute.PhotoViewer> {
                    PredictiveBackGuard(
                        enabled = !appearance.enablePredictiveBack && backStack.size > 1,
                        onBack = ::handleBack,
                    ) {
                        PhotoViewerScreen(
                            assets = viewerAssets.ifEmpty { state.selectedBundles.map { it.asset } },
                            initialPage = viewerInitialPage,
                            onBack = ::popOne,
                        )
                    }
                }

                entry<EditorRoute.GalleryPicker> {
                    PredictiveBackGuard(
                        enabled = backStack.lastOrNull() == EditorRoute.GalleryPicker &&
                            (!appearance.enablePredictiveBack || state.isProcessing),
                        onBack = ::handleBack,
                    ) {
                        val source = gallerySource
                        if (source != null) {
                            GalleryPickerScreen(
                                gallerySource = source,
                                isProcessing = state.isProcessing,
                                prefetch = galleryPrefetch,
                                onPrefetchConsumed = { galleryPrefetch = null },
                                onPreviewPhoto = { assets, index ->
                                    viewerAssets = assets
                                    viewerInitialPage = index
                                    pushUnique(EditorRoute.PhotoViewer)
                                },
                                onConfirmSelection = { assets ->
                                    controller.consumeGallerySelection(
                                        assets = assets,
                                        onPopGallery = ::popOne,
                                        onLoaded = ::showPhotoEditor,
                                    )
                                },
                                onBack = {
                                    controller.cancelGallerySelection()
                                    popOne()
                                },
                            )
                        }
                    }
                }

                entry<EditorRoute.CloneExif> {
                    PredictiveBackGuard(
                        enabled = backStack.lastOrNull() == EditorRoute.CloneExif &&
                            (!appearance.enablePredictiveBack || state.isProcessing),
                        onBack = ::handleBack,
                    ) {
                        CloneExifScreen(
                            sourceBundle = state.primaryBundle,
                            targetAssets = controller.cloneTargetAssets,
                            selectedItemIds = controller.cloneSelectedItemIds,
                            isProcessing = state.isProcessing,
                            onSelectedItemIdsChange = controller::updateCloneSelectedItemIds,
                            onPickTargetPhotos = {
                                controller.openCloneTargetPicker(
                                    photoPicker = photoPicker,
                                    hasGallerySource = gallerySource != null,
                                    onOpenGallery = openGalleryRoute,
                                )
                            },
                            onApplyClone = { patch ->
                                controller.requestApplyClone(
                                    patch = patch,
                                    onComplete = ::popCloneExifIfTop,
                                )
                            },
                            onBack = ::popCloneExifIfTop,
                        )
                    }
                }

                entry<EditorRoute.RawTags> {
                    PredictiveBackGuard(
                        enabled = !appearance.enablePredictiveBack && backStack.size > 1,
                        onBack = ::handleBack,
                    ) {
                        RawTagsScreen(
                            tags = state.primaryBundle?.rawTags.orEmpty(),
                            overrides = state.pendingPatch.rawTagOverrides,
                            removals = state.pendingPatch.rawTagRemovals.toSet(),
                            onSetOverride = controller::setRawTagOverride,
                            onMarkRemoval = controller::markRawTagRemoval,
                            onRevertTag = controller::revertRawTag,
                            onBack = ::popOne,
                        )
                    }
                }

                entry<EditorRoute.History> {
                    PredictiveBackGuard(
                        enabled = !appearance.enablePredictiveBack && backStack.size > 1,
                        onBack = ::handleBack,
                    ) {
                        HistoryScreen(
                            batches = state.historyBatches,
                            notice = state.historyNotice,
                            isProcessing = state.isProcessing,
                            onRestoreBatch = controller::restoreBatch,
                            onClearHistory = controller::clearHistory,
                            onBack = ::popOne,
                        )
                    }
                }

                entry<EditorRoute.Settings> {
                    PredictiveBackGuard(
                        enabled = !appearance.enablePredictiveBack && backStack.size > 1,
                        onBack = ::handleBack,
                    ) {
                        SettingsScreen(
                            appVersion = appVersion,
                            onOpenAbout = { pushUnique(EditorRoute.About) },
                            onBack = ::popOne,
                            photoPickerMode = photoPickerOptions?.let { controller.pickerMode },
                            onPhotoPickerModeChange = { mode ->
                                controller.updatePickerMode(mode, photoPickerOptions?.onModeChange)
                            },
                            mediaManagementOptions = mediaManagementOptions,
                            saveModePreference = controller.saveModePreference,
                            onSaveModePreferenceChange = { pref ->
                                controller.updateSaveModePreference(pref, saveModePreferenceOptions?.onPreferenceChange)
                            },
                            appearanceConfig = appearance,
                            onAppearanceChange = { next ->
                                appearance = next
                                appearanceOptions?.onConfigChange?.invoke(next)
                            },
                        )
                    }
                }

                entry<EditorRoute.About> {
                    PredictiveBackGuard(
                        enabled = !appearance.enablePredictiveBack && backStack.size > 1,
                        onBack = ::handleBack,
                    ) {
                        AboutScreen(
                            appVersion = appVersion,
                            onBack = ::popOne,
                            onOpenLicenses = { pushUnique(EditorRoute.Licenses) },
                        )
                    }
                }

                entry<EditorRoute.Licenses> {
                    PredictiveBackGuard(
                        enabled = !appearance.enablePredictiveBack && backStack.size > 1,
                        onBack = ::handleBack,
                    ) {
                        LicensesScreen(onBack = ::popOne)
                    }
                }
            }

            TimeEditBottomSheet(
                show = state.showTimeSheet,
                initialDateTime = state.pendingPatch.newDateTimeOriginal
                    ?: state.primaryBundle?.structured?.dateTimeOriginal
                    ?: "2026:01:01 12:00:00",
                isBatchMode = state.isBatchMode,
                initialPlan = state.batchTimePlan,
                onDismiss = controller::dismissTimeSheet,
                onApplySingleTime = controller::applySingleTime,
                onApplyBatchPlan = controller::applyBatchTimePlan,
            )

            LocationEditDialog(
                show = state.showLocationDialog,
                initialLatitude = state.pendingPatch.newLatitudeWgs84
                    ?: state.primaryBundle?.structured?.latitudeWgs84,
                initialLongitude = state.pendingPatch.newLongitudeWgs84
                    ?: state.primaryBundle?.structured?.longitudeWgs84,
                onConfirm = controller::applyLocation,
                onDismiss = controller::dismissLocationDialog,
            )

            TextMetadataEditDialog(
                show = state.showArtistDialog,
                title = appStrings.artistDialogTitle,
                summary = appStrings.artistDialogSummary,
                label = appStrings.artistDialogLabel,
                initialValue = if (state.pendingPatch.clearArtist) {
                    ""
                } else {
                    state.pendingPatch.newArtist ?: state.primaryBundle?.structured?.artist.orEmpty()
                },
                onConfirm = controller::applyArtist,
                onClear = controller::clearArtist,
                onDismiss = controller::dismissArtistDialog,
            )

            TextMetadataEditDialog(
                show = state.showSoftwareDialog,
                title = appStrings.softwareDialogTitle,
                summary = appStrings.softwareDialogSummary,
                label = appStrings.softwareDialogLabel,
                initialValue = if (state.pendingPatch.clearSoftware) {
                    ""
                } else {
                    state.pendingPatch.newSoftware ?: state.primaryBundle?.structured?.software.orEmpty()
                },
                onConfirm = controller::applySoftware,
                onClear = controller::clearSoftware,
                onDismiss = controller::dismissSoftwareDialog,
            )

            PrivacyCleanDialog(
                show = state.showPrivacySheet,
                selectedOptions = state.selectedPrivacyOptions,
                onToggleOption = controller::togglePrivacyOption,
                onConfirmClean = controller::confirmPrivacyClean,
                onDismiss = controller::dismissPrivacySheet,
            )

            val isCloneSaveSheet = controller.showCloneSaveSheet
            SaveModeBottomSheet(
                show = state.showSaveSheet || isCloneSaveSheet,
                canModifyOriginal = if (isCloneSaveSheet) {
                    controller.canModifyCloneTargets()
                } else {
                    state.canModifyOriginalForEdit(repository.supportsInPlaceExifEdit)
                },
                disabledReason = if (isCloneSaveSheet) {
                    controller.cloneInPlaceDisableReason()
                } else {
                    state.inPlaceDisableReason(repository.supportsInPlaceExifEdit)
                },
                onConfirmSave = { mode, rememberChoice ->
                    if (rememberChoice) {
                        val nextPref = if (mode == SaveMode.MODIFY_ORIGINAL) {
                            SaveModePreference.MODIFY_ORIGINAL
                        } else {
                            SaveModePreference.SAVE_AS_NEW
                        }
                        controller.updateSaveModePreference(nextPref, saveModePreferenceOptions?.onPreferenceChange)
                    }
                    if (isCloneSaveSheet) {
                        controller.confirmCloneSave(mode, onComplete = ::popCloneExifIfTop)
                    } else {
                        controller.confirmSave(mode)
                    }
                },
                onDismiss = {
                    if (isCloneSaveSheet) {
                        controller.dismissCloneSaveSheet()
                    } else {
                        controller.dismissSaveSheet()
                    }
                },
                // 只有需要相册读写权限的平台（iOS）才显示：先授权，再从相册重选一次，
                // 否则用户拿到的是只读副本，永远看不到「修改原图」可用。
                onRequestAlbumAccess = if (repository.supportsInPlaceExifEdit || isCloneSaveSheet) {
                    null
                } else {
                    {
                        controller.requestAlbumAccessAndRepick {
                            controller.openPhotoPicker(
                                append = false,
                                photoPicker = photoPicker,
                                hasGallerySource = gallerySource != null,
                                onOpenGallery = openGalleryRoute,
                                onLoaded = ::showPhotoEditor,
                            )
                        }
                    }
                },
                livePhotoSaveAsNewWarning = if (!repository.supportsInPlaceExifEdit &&
                    (
                        (!isCloneSaveSheet && state.selectedBundles.any { it.asset.isLiveOrMotionPhoto }) ||
                            (isCloneSaveSheet && controller.cloneTargetAssets.any { it.isLiveOrMotionPhoto })
                        )
                ) {
                    appStrings.saveModeIosLivePhotoWarning
                } else {
                    null
                },
            )

            DiscardChangesDialog(
                show = controller.showDiscardDialog,
                onCancel = controller::dismissDiscardDialog,
                onDiscard = { controller.discardEditorAndHome(onNavigateHome = ::popToRoot) },
            )

            WelcomeDialog(
                show = showWelcomeDialog,
                useIosMessage = photoPickerOptions == null && mediaManagementOptions == null,
                onDismiss = onDismissWelcomeDialog,
            )

            inAppToastMessage.value?.let { msg ->
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    AppToast(
                        message = msg,
                        modifier = Modifier
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                    )
                }
            }
        }
    }
}

/** 关闭预测性返回手势时在路由内部拦截系统返回，跳过跟手缩放动画直接退场。 */
@Composable
private fun PredictiveBackGuard(
    enabled: Boolean,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    PredictiveBackHandler(
        enabled = enabled,
        onProgress = {},
        onCommit = onBack,
        onCancel = {},
    )
    content()
}
