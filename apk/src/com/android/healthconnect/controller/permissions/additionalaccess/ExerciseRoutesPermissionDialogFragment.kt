/*
 * Copyright 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 *
 */

package com.android.healthconnect.controller.permissions.additionalaccess

import android.content.Intent.EXTRA_PACKAGE_NAME
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.ImageView
import android.widget.RadioGroup
import android.widget.TextView
import androidx.annotation.IdRes
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.permissions.additionalaccess.api.PermissionUiState
import com.android.healthconnect.controller.permissions.additionalaccess.api.PermissionUiState.ALWAYS_ALLOW
import com.android.healthconnect.controller.permissions.additionalaccess.api.PermissionUiState.ASK_EVERY_TIME
import com.android.healthconnect.controller.permissions.additionalaccess.api.PermissionUiState.NEVER_ALLOW
import com.android.healthconnect.controller.permissions.app.AppPermissionViewModel
import com.android.healthconnect.controller.shared.dialog.AlertDialogBuilder
import com.android.healthconnect.controller.utils.logging.AdditionalAccessElement.EXERCISE_ROUTES_ALLOW_ALL_BUTTON
import com.android.healthconnect.controller.utils.logging.AdditionalAccessElement.EXERCISE_ROUTES_ASK_BUTTON
import com.android.healthconnect.controller.utils.logging.AdditionalAccessElement.EXERCISE_ROUTES_DIALOG_CONTAINER
import com.android.healthconnect.controller.utils.logging.AdditionalAccessElement.EXERCISE_ROUTES_DIALOG_DENY_BUTTON
import com.android.healthconnect.controller.utils.logging.ErrorPageElement.UNKNOWN_ELEMENT
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthfitness.flags.Flags
import com.android.settingslib.widget.SettingsThemeHelper
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

/** Dialog fragment to allow the user to change Exercise routes permission state. */
@AndroidEntryPoint(DialogFragment::class)
class ExerciseRoutesPermissionDialogFragment : Hilt_ExerciseRoutesPermissionDialogFragment() {

    @Inject lateinit var logger: HealthConnectLogger

    private lateinit var permissionRadioGroup: RadioGroup
    private lateinit var appIcon: ImageView
    private lateinit var packageName: String

    private val viewModel: AdditionalAccessViewModel by activityViewModels()
    private val permissionsViewModel: AppPermissionViewModel by activityViewModels()
    private val permissionChangedListener = RadioGroup.OnCheckedChangeListener { _, selectedId ->
        val updateRouteAction = { exerciseRouteNewState: PermissionUiState ->
            if (Flags.healthPermissionReaderImprovements()) {
                lifecycleScope.launch {
                    viewModel.updateExerciseRouteStateAndRefreshUi(
                        packageName,
                        exerciseRouteNewState,
                    )
                }
            } else {
                viewModel.updateExerciseRouteState(packageName, exerciseRouteNewState)
            }
        }

        when (selectedId) {
            R.id.radio_button_always_allow -> {
                updateRouteAction(ALWAYS_ALLOW)
                logger.logInteraction(EXERCISE_ROUTES_ALLOW_ALL_BUTTON)
            }
            R.id.radio_button_ask -> {
                updateRouteAction(ASK_EVERY_TIME)
                logger.logInteraction(EXERCISE_ROUTES_ASK_BUTTON)
            }
            R.id.radio_button_revoke -> {
                updateRouteAction(NEVER_ALLOW)
                logger.logInteraction(EXERCISE_ROUTES_DIALOG_DENY_BUTTON)
            }
        }
        this.dismiss()
    }
    private val extraLogger = {
        logger.logImpression(EXERCISE_ROUTES_ALLOW_ALL_BUTTON)
        logger.logImpression(EXERCISE_ROUTES_ASK_BUTTON)
        logger.logImpression(EXERCISE_ROUTES_DIALOG_DENY_BUTTON)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): AlertDialog {
        val view =
            layoutInflater.inflate(
                if (SettingsThemeHelper.isExpressiveTheme(requireContext()))
                    R.layout.dialog_exercise_routes_permission_expressive
                else R.layout.dialog_exercise_routes_permission_legacy,
                null,
            )

        val packageNameExtra = requireArguments().getString(EXTRA_PACKAGE_NAME)
        if (packageNameExtra.isNullOrEmpty()) {
            Log.e(TAG, "Invalid Intent Extras, finishing.")
            return AlertDialogBuilder(this, UNKNOWN_ELEMENT).create()
        }
        packageName = packageNameExtra

        setupMessage(view)
        setupAppIcon(view)
        setupPermissionRadioGroup(view)

        return AlertDialogBuilder(this, EXERCISE_ROUTES_DIALOG_CONTAINER)
            .setAdditionalLogging(extraLogger)
            .setView(view)
            .create()
    }

    private fun setupMessage(view: View) {
        val dialogMessage = view.findViewById(R.id.dialog_message) as TextView
        permissionsViewModel.appInfo.observe(this) { app ->
            dialogMessage.text = getString(R.string.route_permissions_summary, app.appName)
        }
    }

    private fun setupAppIcon(view: View) {
        appIcon = view.findViewById(R.id.dialog_icon) ?: return
        permissionsViewModel.appInfo.observe(this) { app -> appIcon.setImageDrawable(app.icon) }
    }

    private fun setupPermissionRadioGroup(view: View) {
        permissionRadioGroup = view.findViewById(R.id.radio_group_route_permission)
        permissionRadioGroup.apply {
            val state = viewModel.additionalAccessState.value?.exerciseRoutePermissionUIState
            if (state != null) {
                setOnCheckedChangeListener(null)
                check(getId(state))
            }
            setOnCheckedChangeListener(permissionChangedListener)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewModel.additionalAccessState.observe(viewLifecycleOwner) { screenState ->
            permissionRadioGroup.check(getId(screenState.exerciseRoutePermissionUIState))
        }
    }

    fun setPackageName(packageName: String) {
        this.packageName = packageName
    }

    @IdRes
    private fun getId(currentState: PermissionUiState): Int {
        return when (currentState) {
            ALWAYS_ALLOW -> R.id.radio_button_always_allow
            NEVER_ALLOW -> R.id.radio_button_revoke
            else -> R.id.radio_button_ask
        }
    }

    companion object {
        private const val TAG = "ERPermissionDialog"

        fun createDialog(packageName: String): ExerciseRoutesPermissionDialogFragment {
            return ExerciseRoutesPermissionDialogFragment().apply {
                arguments = Bundle().apply { putString(EXTRA_PACKAGE_NAME, packageName) }
            }
        }
    }
}
