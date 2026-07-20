/*
 * Copyright (C) 2025 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.healthconnect.controller.matchmaking

import android.health.connect.HealthConnectManager.EXTRA_EXCLUDED_DATA_SOURCES
import android.health.connect.HealthConnectManager.EXTRA_INCLUDED_DATA_SOURCES
import android.health.connect.HealthConnectManager.EXTRA_MATCHMAKING_MODE
import android.health.connect.HealthConnectManager.EXTRA_RECORD_TYPES
import android.health.connect.MatchmakingRequest.MATCHMAKING_MODE_DISCOVER_WRITERS
import android.health.connect.common.DeviceUtils
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowManager.LayoutParams.SYSTEM_FLAG_HIDE_NON_SYSTEM_OVERLAY_WINDOWS
import androidx.activity.viewModels
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DEFAULT_ARGS_KEY
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.shared.dialog.HealthConnectBottomSheetDialogFragment
import com.android.healthconnect.controller.utils.activity.EmbeddingUtils.maybeRedirectIntoTwoPaneSettings
import com.android.healthfitness.beta.Flags.matchmakingReads
import com.android.healthfitness.flags.Flags.deviceDataProvidersApi
import com.android.settingslib.widget.SettingsThemeHelper
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint(FragmentActivity::class)
class MatchmakingActivity :
    Hilt_MatchmakingActivity(), HealthConnectBottomSheetDialogFragment.OnCancelListener {
    @Inject lateinit var deviceUtils: DeviceUtils

    private val viewModel: MatchmakingViewModel by viewModels()

    /**
     * Proactively isolates the ViewModel's state from external input. Because this Activity is
     * exported, the incoming Intent extras are untrusted. To prevent ComponentActivity's default
     * behavior from seeding the Hilt ViewModel's SavedStateHandle (via DEFAULT_ARGS_KEY), we clear
     * the default arguments bundle during creation.
     */
    override val defaultViewModelCreationExtras: CreationExtras
        get() =
            MutableCreationExtras(super.defaultViewModelCreationExtras).apply {
                set(DEFAULT_ARGS_KEY, Bundle.EMPTY)
            }

    private var bottomSheet: HealthConnectBottomSheetDialogFragment? = null

    private var loadingView: View? = null

    private var errorView: View? = null

    companion object {

        private const val TAG = "MatchmakingActivity"

        private const val BOTTOM_SHEET_TAG = "MatchmakingBottomSheet"
    }

    override fun onCreate(savedInstanceState: Bundle?) {

        super.onCreate(savedInstanceState)

        if (SettingsThemeHelper.isExpressiveTheme(this)) {
            setTheme(R.style.Theme_HealthConnect_MatchMakingActivity_Overlay_Expressive)
        } else {
            setTheme(R.style.Theme_HealthConnect_MatchMakingActivity_Overlay)
        }

        // This flag ensures a non system app cannot show an overlay on Health Connect. b/313425281
        window.addSystemFlags(SYSTEM_FLAG_HIDE_NON_SYSTEM_OVERLAY_WINDOWS)

        // Handles unsupported devices and user profiles.
        if (!deviceUtils.isHealthConnectFullyAvailable(this)) {
            Log.e(TAG, "Health connect is not available for this user or hardware, finishing!")
            finishWithCancelResult()
            return
        }

        if (maybeRedirectIntoTwoPaneSettings(this)) {
            finishWithCancelResult()

            return
        }

        val callingPackage = callingPackage

        if (callingPackage == null) {
            Log.e(TAG, "Calling package is null, finishing!")
            finishWithCancelResult()
            return
        }

        val recordTypeNames = intent.getStringArrayExtra(EXTRA_RECORD_TYPES)

        var includedDataSources: Array<String>? = null
        var excludedDataSources: Array<String>? = null

        if (deviceDataProvidersApi()) {
            includedDataSources = intent.getStringArrayExtra(EXTRA_INCLUDED_DATA_SOURCES)
            excludedDataSources = intent.getStringArrayExtra(EXTRA_EXCLUDED_DATA_SOURCES)

            // Fail if both are non-empty.
            if (!includedDataSources.isNullOrEmpty() && !excludedDataSources.isNullOrEmpty()) {
                finishWithCancelResult()
                return
            }
        }

        val matchmakingMode =
            if (matchmakingReads()) {
                intent.getIntExtra(EXTRA_MATCHMAKING_MODE, MATCHMAKING_MODE_DISCOVER_WRITERS)
            } else {
                MATCHMAKING_MODE_DISCOVER_WRITERS
            }

        setContentView(R.layout.activity_matchmaking)
        loadingView = findViewById(R.id.loading)
        errorView = findViewById(R.id.error_view)

        if (savedInstanceState == null) {
            viewModel.loadMatchmakingData(
                callingPackage,
                recordTypeNames,
                includedDataSources,
                excludedDataSources,
                matchmakingMode,
            )
        }

        viewModel.matchmakingState.observe(this) { state ->
            when (state) {
                is MatchmakingViewModel.MatchmakingState.Loading -> {
                    loadingView?.isVisible = true
                    errorView?.isVisible = false
                }

                is MatchmakingViewModel.MatchmakingState.LoadingFailed -> {
                    loadingView?.isVisible = false
                    errorView?.isVisible = true
                    finishWithCancelResult()
                }

                is MatchmakingViewModel.MatchmakingState.WithData -> {
                    loadingView?.isVisible = false
                    errorView?.isVisible = false
                    if (state.matchingApps.isEmpty() && state.matchingDevices.isEmpty()) {
                        finishWithCancelResult()
                    } else {
                        if (savedInstanceState == null) {
                            bottomSheet =
                                HealthConnectBottomSheetDialogFragment.newInstance(
                                    MatchmakingFragment::class.java
                                )

                            bottomSheet?.show(supportFragmentManager, BOTTOM_SHEET_TAG)
                        }
                    }
                }
            }
        }
    }

    override fun onDialogCanceled() {
        val callingPackage = callingPackage
        if (callingPackage != null) {
            viewModel.removeAllPermissionsFromGrantedList(callingPackage)
        }
        finishWithCancelResult()
    }

    private fun finishWithCancelResult() {
        setResult(RESULT_CANCELED)
        finish()
    }
}
