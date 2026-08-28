/*
 * Copyright (C) 2024 The Android Open Source Project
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
 *
 *
 */
package com.android.healthconnect.controller.permissions.app.wear

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.permissions.app.AppPermissionViewModel
import com.android.healthconnect.controller.permissions.data.FitnessPermissionStrings
import com.android.healthconnect.controller.permissions.data.HealthPermission.AdditionalPermission
import com.android.healthconnect.controller.shared.WearPermissionsPaddingValues
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthfitness.flags.Flags
import com.android.permissioncontroller.wear.permission.components.ScrollableScreen
import com.android.permissioncontroller.wear.permission.components.material3.WearPermissionToggleControl
import com.android.permissioncontroller.wear.permission.components.material3.WearPermissionToggleControlType
import kotlinx.coroutines.launch

/**
 * Wear View App Permissions Screen. This screen includes: Allow/Deny foreground and background
 * health permissions for an app.
 */
@Composable
fun WearViewAppPermissionsScreen(viewModel: AppPermissionViewModel) {
    val coroutineScope = rememberCoroutineScope()
    val res = LocalContext.current.resources
    val appMetadata: State<AppMetadata?> = viewModel.appInfo.observeAsState(null)
    val appName = appMetadata.value?.appName ?: ""
    val packageName = appMetadata.value?.packageName ?: ""
    val allFitnessPermissionsGranted by viewModel.allFitnessPermissionsGranted.observeAsState(false)
    val grantedFitnessPermissions by viewModel.grantedFitnessPermissions.observeAsState(emptyList())
    val allFitnessPermissions = viewModel.fitnessPermissions.observeAsState(emptyList())
    val allDataTypes =
        allFitnessPermissions.value.map { permission ->
            stringResource(
                FitnessPermissionStrings.fromPermissionType(permission.fitnessPermissionType)
                    .uppercaseLabel
            )
        }
    val checkedStates =
        remember(allFitnessPermissions.value) { // Recalculate when permissions change
            mutableStateListOf<Boolean>(
                *(allFitnessPermissions.value)
                    .map { perm ->
                        grantedFitnessPermissions.any { grantedPerm ->
                            perm.fitnessPermissionType == grantedPerm.fitnessPermissionType
                        }
                    }
                    .toTypedArray()
            )
        }

    // Background read permission request state.
    val allRequestedAdditionalPermissions by
        viewModel.additionalPermissions.observeAsState(emptyList())
    val backgroundReadPermissionRequested by
        remember(allRequestedAdditionalPermissions) {
            derivedStateOf {
                allRequestedAdditionalPermissions.any { it.isBackgroundReadPermission() }
            }
        }
    // Background read permission grant state.
    val grantedAdditionalPermissions by
        viewModel.grantedAdditionalPermissions.observeAsState(emptySet())
    val allowAllTheTimeGranted by
        remember(grantedAdditionalPermissions) {
            derivedStateOf { grantedAdditionalPermissions.any { it.isBackgroundReadPermission() } }
        }

    val atLeastOneFitnessPermissionGranted by
        viewModel.atLeastOneFitnessPermissionGranted.observeAsState(false)

    ScrollableScreen(
        asScalingList = true,
        showTimeText = true,
        title = res.getString(R.string.fitness_and_wellness),
    ) {
        // Allow all toggle.
        item {
            var isAllowAllChecked by remember { mutableStateOf(allFitnessPermissionsGranted) }
            val allDataTypesSelected by
                remember(checkedStates) { derivedStateOf { checkedStates.all { it } } }
            // Update isAllowAllChecked when allFitnessPermissionsGranted changes.
            LaunchedEffect(allFitnessPermissionsGranted) {
                isAllowAllChecked = allFitnessPermissionsGranted
            }
            WearPermissionToggleControl(
                checked = isAllowAllChecked,
                onCheckedChanged = { isChecked ->
                    isAllowAllChecked = isChecked
                    for (i in checkedStates.indices) {
                        checkedStates[i] = isChecked
                    }
                    if (Flags.healthPermissionReaderImprovements()) {
                        coroutineScope.launch {
                            if (isChecked) {
                                viewModel.grantAllFitness(packageName)
                            } else {
                                viewModel.revokeAllFitnessAndMaybeAdditional(packageName)
                            }
                        }
                    } else {
                        if (isChecked) {
                            viewModel.grantAllFitnessPermissions(packageName)
                        } else {
                            viewModel.revokeAllFitnessAndMaybeAdditionalPermissions(packageName)
                        }
                    }
                },
                label = res.getString(R.string.request_permissions_allow_all),
                toggleControl = WearPermissionToggleControlType.Switch,
                modifier = Modifier.fillMaxWidth(),
                enabled = true,
            )
        }

        // Granular data type toggles.
        item {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(WearPermissionsPaddingValues.allowedToReadHeaderPaddingValues),
                horizontalArrangement = Arrangement.Start,
            ) {
                Text(res.getString(R.string.allowed_to_read))
            }
        }
        items(allDataTypes.size) { index ->
            val dataType = allDataTypes[index]
            val isChecked = checkedStates[index]
            WearPermissionToggleControl(
                checked = isChecked,
                onCheckedChanged = { newCheckedValue ->
                    checkedStates[index] = newCheckedValue
                    if (Flags.healthPermissionReaderImprovements()) {
                        coroutineScope.launch {
                            viewModel.updateFitnessPermissions(
                                packageName,
                                listOf(allFitnessPermissions.value[index]),
                                newCheckedValue as Boolean,
                            )
                        }
                    } else {
                        viewModel.updatePermission(
                            packageName,
                            allFitnessPermissions.value[index],
                            newCheckedValue as Boolean,
                        )
                    }
                },
                label = dataType,
                toggleControl = WearPermissionToggleControlType.Switch,
                modifier = Modifier.fillMaxWidth(),
                enabled = true,
            )
        }
        item {
            Row(
                horizontalArrangement = Arrangement.Start,
                modifier =
                    Modifier.padding(WearPermissionsPaddingValues.givePermissionPromptPaddingValues),
            ) {
                Text(
                    text = res.getString(R.string.give_permission_prompt, appName),
                    style = MaterialTheme.typography.caption2,
                )
            }
        }

        // Only render background permission selection if the app has requested it.
        if (backgroundReadPermissionRequested) {
            // Background permission.
            // Allow all the time.
            item {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(
                                WearPermissionsPaddingValues.allowedToAccessHeaderPaddingValues
                            ),
                    horizontalArrangement = Arrangement.Start,
                ) {
                    Text(res.getString(R.string.allowed_to_access))
                }
            }
            item {
                WearPermissionToggleControl(
                    checked = allowAllTheTimeGranted,
                    onCheckedChanged = { checked ->
                        if (checked) {
                            if (Flags.healthPermissionReaderImprovements()) {
                                coroutineScope.launch {
                                    viewModel.updateAdditionalPermissions(
                                        packageName,
                                        listOf(AdditionalPermission.READ_HEALTH_DATA_IN_BACKGROUND),
                                        true,
                                    )
                                }
                            } else {
                                viewModel.updateAdditionalPermission(
                                    packageName,
                                    AdditionalPermission.READ_HEALTH_DATA_IN_BACKGROUND,
                                    true,
                                )
                            }
                        }
                    },
                    label = res.getString(R.string.view_permissions_all_the_time_cap),
                    toggleControl = WearPermissionToggleControlType.Radio,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = atLeastOneFitnessPermissionGranted,
                )
            }
            // Allow while in use. (Deny background read permission.)
            item {
                WearPermissionToggleControl(
                    checked = !allowAllTheTimeGranted,
                    onCheckedChanged = { checked ->
                        if (checked) {
                            if (Flags.healthPermissionReaderImprovements()) {
                                coroutineScope.launch {
                                    viewModel.updateAdditionalPermissions(
                                        packageName,
                                        listOf(AdditionalPermission.READ_HEALTH_DATA_IN_BACKGROUND),
                                        false,
                                    )
                                }
                            } else {
                                viewModel.updateAdditionalPermission(
                                    packageName,
                                    AdditionalPermission.READ_HEALTH_DATA_IN_BACKGROUND,
                                    false,
                                )
                            }
                        }
                    },
                    label = res.getString(R.string.view_permissions_while_in_use_cap),
                    toggleControl = WearPermissionToggleControlType.Radio,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = atLeastOneFitnessPermissionGranted,
                )
            }

            item {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(
                                WearPermissionsPaddingValues.backgroundModeDescriptionPaddingValues
                            ),
                    horizontalArrangement = Arrangement.Start,
                ) {
                    val resourceId =
                        if (!atLeastOneFitnessPermissionGranted) {
                            R.string.additional_access_background_footer
                        } else {
                            if (allowAllTheTimeGranted) {
                                R.string.view_permissions_description_all_the_time
                            } else {
                                R.string.view_permissions_description_while_in_use
                            }
                        }

                    Text(
                        text = res.getString(resourceId, appName),
                        style = MaterialTheme.typography.caption2,
                    )
                }
            }
        }
    }
}
