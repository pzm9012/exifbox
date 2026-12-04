package com.fmyron.exifbox.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import com.fmyron.exifbox.domain.PhotoPickerMode
import com.fmyron.exifbox.domain.PlatformExifRepository
import com.fmyron.exifbox.domain.PlatformGallerySource
import com.fmyron.exifbox.domain.SharedImportEvent
import com.fmyron.exifbox.ui.about.AboutScreen
import com.fmyron.exifbox.ui.history.HistoryScreen
import com.fmyron.exifbox.ui.home.HomeScreen
import com.fmyron.exifbox.ui.picker.GalleryPickerScreen
import com.fmyron.exifbox.ui.rawtags.RawTagsScreen
import com.fmyron.exifbox.ui.settings.PhotoPickerOptions
import com.fmyron.exifbox.ui.settings.SettingsScreen
import com.fmyron.exifbox.ui.sheets.DiscardChangesDialog
import com.fmyron.exifbox.ui.sheets.LocationEditDialog
import com.fmyron.exifbox.ui.sheets.PrivacyCleanBottomSheet
import com.fmyron.exifbox.ui.sheets.SaveModeBottomSheet
import com.fmyron.exifbox.ui.sheets.TimeEditBottomSheet
import com.fmyron.exifbox.ui.workbench.PhotoEditorScreen
import com.fmyron.exifbox.ui.workbench.PlatformPhotoPicker
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

@Serializable
sealed interface EditorRoute : NavKey {
    @Serializable
    data object Workbench : EditorRoute

    @Serializable
    data object PhotoEditor : EditorRoute

    @Serializable
    data object GalleryPicker : EditorRoute

    @Serializable
    data object RawTags : EditorRoute

    @Serializable
    data object History : EditorRoute

    @Serializable
    data object Settings : EditorRoute

    @Serializable
    data object About : EditorRoute
}

@Composable
fun ExifEditorApp(
    repository: PlatformExifRepository,
    photoPicker: PlatformPhotoPicker? = null,
    gallerySource: PlatformGallerySource? = null,
    sharedImportEvent: SharedImportEvent? = null,
    photoPickerOptions: PhotoPickerOptions? = null,
    appVersion: String,
) {
    val themeController = remember {
        // 默认跟随系统深浅色 + 蓝色主题色；动态取色可切换为 ColorSchemeMode.MonetSystem/MonetLight/MonetDark
        ThemeController(
            colorSchemeMode = ColorSchemeMode.System,
            keyColor = Color(0xFF3482FF),
        )
    }

    MiuixTheme(controller = themeController) {
        val scope = rememberCoroutineScope()
        val backStack = rememberNavBackStack<EditorRoute>(EditorRoute.Workbench)
        val controller = remember(repository, scope) {
            ExifEditorController(
                repository = repository,
                scope = scope,
                initialPickerMode = photoPickerOptions?.mode ?: PhotoPickerMode.SYSTEM,
            )
        }

        LaunchedEffect(photoPickerOptions?.mode) {
            controller.syncPickerMode(photoPickerOptions?.mode)
        }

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

        LaunchedEffect(sharedImportEvent?.eventId) {
            val event = sharedImportEvent ?: return@LaunchedEffect
            controller.handleSharedImport(
                assets = event.assets,
                onResetToRoot = ::popToRoot,
                onLoaded = ::showPhotoEditor,
            )
        }

        val state = controller.state

        NavDisplay(
            backStack = backStack,
            onBack = {
                when {
                    backStack.lastOrNull() == EditorRoute.PhotoEditor -> {
                        controller.requestExitEditor(onNavigateHome = ::popToRoot)
                    }
                    backStack.lastOrNull() == EditorRoute.GalleryPicker -> {
                        controller.cancelGallerySelection()
                        popOne()
                    }
                    else -> popOne()
                }
            },
        ) {
            entry<EditorRoute.Workbench> {
                HomeScreen(
                    onPickPhotos = {
                        controller.openPhotoPicker(
                            append = false,
                            photoPicker = photoPicker,
                            hasGallerySource = gallerySource != null,
                            onOpenGallery = { pushUnique(EditorRoute.GalleryPicker) },
                            onLoaded = ::showPhotoEditor,
                        )
                    },
                    onOpenHistory = { pushUnique(EditorRoute.History) },
                    onOpenSettings = { pushUnique(EditorRoute.Settings) },
                )
            }

            entry<EditorRoute.PhotoEditor> {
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
                            onOpenGallery = { pushUnique(EditorRoute.GalleryPicker) },
                            onLoaded = ::showPhotoEditor,
                        )
                    },
                    onSave = controller::openSaveSheet,
                    onOpenTimeSheet = controller::openTimeSheet,
                    onToggleSyncAllTimes = controller::toggleSyncAllTimes,
                    onOpenLocationDialog = controller::openLocationDialog,
                    onClearLocation = controller::clearLocation,
                    onOpenRawTags = { pushUnique(EditorRoute.RawTags) },
                    onOpenPrivacySheet = controller::openPrivacySheet,
                    onOpenSettings = { pushUnique(EditorRoute.Settings) },
                )
            }

            entry<EditorRoute.GalleryPicker> {
                val source = gallerySource
                if (source != null) {
                    GalleryPickerScreen(
                        gallerySource = source,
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

            entry<EditorRoute.RawTags> {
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

            entry<EditorRoute.History> {
                HistoryScreen(
                    batches = state.historyBatches,
                    isProcessing = state.isProcessing,
                    onRestoreBatch = controller::restoreBatch,
                    onBack = ::popOne,
                )
            }

            entry<EditorRoute.Settings> {
                SettingsScreen(
                    appVersion = appVersion,
                    onOpenAbout = { pushUnique(EditorRoute.About) },
                    onBack = ::popOne,
                    photoPickerMode = photoPickerOptions?.let { controller.pickerMode },
                    onPhotoPickerModeChange = { mode ->
                        controller.updatePickerMode(mode, photoPickerOptions?.onModeChange)
                    },
                )
            }

            entry<EditorRoute.About> {
                AboutScreen(
                    appVersion = appVersion,
                    onBack = ::popOne,
                )
            }
        }

        TimeEditBottomSheet(
            show = state.showTimeSheet,
            initialDateTime = state.pendingPatch.newDateTimeOriginal
                ?: state.primaryBundle?.structured?.dateTimeOriginal
                ?: "2026:01:01 12:00:00",
            initialOffset = state.pendingPatch.newOffsetTime
                ?: state.primaryBundle?.structured?.offsetTimeOriginal
                ?: "+08:00",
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

        PrivacyCleanBottomSheet(
            show = state.showPrivacySheet,
            selectedPreset = state.selectedPrivacyPreset,
            onSelectPreset = controller::selectPrivacyPreset,
            onConfirmClean = controller::confirmPrivacyClean,
            onDismiss = controller::dismissPrivacySheet,
        )

        SaveModeBottomSheet(
            show = state.showSaveSheet,
            canModifyOriginal = state.canModifyOriginalForEdit(repository.supportsInPlaceExifEdit),
            disabledReason = state.inPlaceDisableReason(repository.supportsInPlaceExifEdit),
            selectedMode = state.selectedSaveMode,
            onSelectMode = controller::selectSaveMode,
            onConfirmSave = controller::confirmSave,
            onDismiss = controller::dismissSaveSheet,
        )

        DiscardChangesDialog(
            show = controller.showDiscardDialog,
            onCancel = controller::dismissDiscardDialog,
            onDiscard = { controller.discardEditorAndHome(onNavigateHome = ::popToRoot) },
        )
    }
}
