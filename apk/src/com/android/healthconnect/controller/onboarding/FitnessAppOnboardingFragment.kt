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

package com.android.healthconnect.controller.onboarding

import android.content.Intent.EXTRA_PACKAGE_NAME
import android.os.Bundle
import android.view.View
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.preference.PreferenceGroup
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.permissions.data.FitnessPermissionStrings.Companion.fromPermissionType
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission
import com.android.healthconnect.controller.permissions.data.PermissionsAccessType
import com.android.healthconnect.controller.shared.Constants.EXTRA_APP_NAME
import com.android.healthconnect.controller.shared.HealthDataCategoryExtensions.fromFitnessPermissionType
import com.android.healthconnect.controller.shared.HealthDataCategoryExtensions.icon
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.shared.preference.HealthMainSwitchPreference
import com.android.healthconnect.controller.shared.preference.HealthSetupFragment
import com.android.healthconnect.controller.shared.preference.HealthSwitchPreference
import com.android.healthconnect.controller.shared.preference.addIntroOrAppHeaderPreference
import com.android.healthconnect.controller.utils.DeviceInfoUtils
import com.android.healthconnect.controller.utils.LocaleSorter.sortByLocale
import com.android.healthconnect.controller.utils.logging.FitnessAppOnboardingPageElement
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.PageName
import com.android.healthconnect.controller.utils.pref
import com.android.healthfitness.flags.Flags
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

/**
 * Shows all the [FitnessPermission]s of an app. The user can toggle on/off any or all permissions.
 * The permissions are only changed in the [PackageManager] if the user clicks on "Done".
 */
@AndroidEntryPoint(HealthSetupFragment::class)
class FitnessAppOnboardingFragment : Hilt_FitnessAppOnboardingFragment() {

    @Inject lateinit var healthPermissionReader: HealthPermissionReader
    @Inject lateinit var deviceInfoUtils: DeviceInfoUtils
    @Inject lateinit var logger: HealthConnectLogger

    companion object {
        private const val ALLOW_ALL_PREFERENCE = "allow_all_preference"
        private const val READ_CATEGORY = "read_permission_category"
        private const val WRITE_CATEGORY = "write_permission_category"
        private const val APP_HEADER_PREFERENCE = "app_header_preference"
        private const val DETAILS_PREFERENCE = "details_preference"
    }

    private var packageName: String = ""
    private var appName: String = ""

    private val onboardingViewModel: OnboardingViewModel by activityViewModels()
    private val viewModel: FitnessAppOnboardingViewModel by viewModels()
    private val detailsPreference: PermissionDetailsPreference by pref(DETAILS_PREFERENCE)
    private val allowAllPreference: HealthMainSwitchPreference by pref(ALLOW_ALL_PREFERENCE)
    private val readPermissionCategory: PreferenceGroup by pref(READ_CATEGORY)
    private val writePermissionCategory: PreferenceGroup by pref(WRITE_CATEGORY)

    init {
        this.setPageName(PageName.FITNESS_APP_ONBOARDING_PAGE)
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.fitness_app_onboarding_screen, rootKey)

        allowAllPreference.logNameActive =
            FitnessAppOnboardingPageElement.FITNESS_APP_ONBOARDING_ALLOW_ALL_BUTTON
        allowAllPreference.logNameInactive =
            FitnessAppOnboardingPageElement.FITNESS_APP_ONBOARDING_ALLOW_ALL_BUTTON
        allowAllPreference.isChecked = false
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val doneButton = getPrimaryButtonFull()
        doneButton.text = getString(R.string.delete_dialog_done_button)
        logger.logImpression(FitnessAppOnboardingPageElement.FITNESS_APP_ONBOARDING_DONE_BUTTON)
        doneButton.setOnClickListener {
            logger.logInteraction(
                FitnessAppOnboardingPageElement.FITNESS_APP_ONBOARDING_DONE_BUTTON
            )
            if (Flags.healthPermissionReaderImprovements()) {
                lifecycleScope.launch {
                    findNavController().popBackStack()
                    viewModel.done()
                }
            } else {
                findNavController().popBackStack()
                viewModel.legacyDone()
            }
        }

        val backButton = getSecondaryButton()
        backButton.text = getString(R.string.back_button)
        logger.logImpression(FitnessAppOnboardingPageElement.FITNESS_APP_ONBOARDING_BACK_BUTTON)
        backButton.setOnClickListener {
            logger.logInteraction(
                FitnessAppOnboardingPageElement.FITNESS_APP_ONBOARDING_BACK_BUTTON
            )
            findNavController().popBackStack()
        }

        if (
            requireArguments().containsKey(EXTRA_PACKAGE_NAME) &&
                requireArguments().getString(EXTRA_PACKAGE_NAME) != null
        ) {
            packageName = requireArguments().getString(EXTRA_PACKAGE_NAME)!!
        }
        if (
            requireArguments().containsKey(EXTRA_APP_NAME) &&
                requireArguments().getString(EXTRA_APP_NAME) != null
        ) {
            appName = requireArguments().getString(EXTRA_APP_NAME)!!
        }

        viewModel.init(packageName)

        viewModel.fitnessAppOnboardingFragmentState.observe(viewLifecycleOwner) { state ->
            when (state) {
                is FitnessAppOnboardingViewModel.FitnessAppOnboardingFragmentState.NoFitnessData -> {
                    // TODO handle back stack in tests
                    // findNavController().popBackStack()
                }
                is FitnessAppOnboardingViewModel.FitnessAppOnboardingFragmentState.ShowFitnessRead -> {
                    setupHeader(state.appMetadata, state)
                    updatePermissions(state.permissionsMap)
                }
                is FitnessAppOnboardingViewModel.FitnessAppOnboardingFragmentState.ShowFitnessWrite -> {
                    setupHeader(state.appMetadata, state)
                    updatePermissions(state.permissionsMap)
                }
                is FitnessAppOnboardingViewModel.FitnessAppOnboardingFragmentState.ShowFitnessReadWrite -> {
                    setupHeader(state.appMetadata, state)
                    updatePermissions(state.permissionsMap)
                }
            }
        }

        setupAllowAllPreference()
    }

    private fun setupHeader(
        appMetadata: AppMetadata,
        screenState: FitnessAppOnboardingViewModel.FitnessAppOnboardingFragmentState,
    ) {
        addIntroOrAppHeaderPreference(preferenceScreen, requireContext(), appMetadata)
        logger.logImpression(
            FitnessAppOnboardingPageElement.FITNESS_APP_ONBOARDING_PRIVACY_POLICY_LINK
        )
        logger.logImpression(FitnessAppOnboardingPageElement.FITNESS_APP_ONBOARDING_LEARN_MORE_LINK)

        val onRationaleLinkClicked = {
            val startRationaleIntent =
                healthPermissionReader.getApplicationRationaleIntent(appMetadata.packageName)
            logger.logInteraction(
                FitnessAppOnboardingPageElement.FITNESS_APP_ONBOARDING_PRIVACY_POLICY_LINK
            )
            startActivity(startRationaleIntent)
        }
        detailsPreference.bind(
            appMetadata = appMetadata,
            screenState = screenState,
            onRationaleLinkClicked = onRationaleLinkClicked,
            onLearnMoreClicked = {
                logger.logInteraction(
                    FitnessAppOnboardingPageElement.FITNESS_APP_ONBOARDING_LEARN_MORE_LINK
                )
                deviceInfoUtils.openHealthFitnessPermissionsLearnMoreLink(requireActivity())
            },
        )
    }

    private fun setupAllowAllPreference() {

        allowAllPreference.isVisible = true
        val onChecked = suspend {
            viewModel.updateAllPermissions(true)
            true
        }
        val onUnchecked = suspend {
            viewModel.updateAllPermissions(false)
            true
        }

        allowAllPreference.setUpStateManagement(
            viewLifecycleOwner,
            viewModel.allFitnessPermissionsGranted,
            onChecked,
            onUnchecked,
        )
    }

    private fun updatePermissions(permsMap: Map<FitnessPermission, Boolean>) {
        readPermissionCategory.removeAll()
        writePermissionCategory.removeAll()

        permsMap.entries
            .sortByLocale {
                requireContext()
                    .getString(fromPermissionType(it.key.fitnessPermissionType).uppercaseLabel)
            }
            .forEach { (permission, isGranted) ->
                val category =
                    if (permission.permissionsAccessType == PermissionsAccessType.READ) {
                        readPermissionCategory
                    } else {
                        writePermissionCategory
                    }

                val preference =
                    HealthSwitchPreference(requireContext()).also { it ->
                        it.isChecked = isGranted
                        val healthCategory =
                            fromFitnessPermissionType(permission.fitnessPermissionType)
                        it.icon = healthCategory.icon(requireContext())
                        it.setTitle(
                            fromPermissionType(permission.fitnessPermissionType).uppercaseLabel
                        )
                        it.logNameActive =
                            FitnessAppOnboardingPageElement.FITNESS_APP_ONBOARDING_PERMISSION_BUTTON
                        it.logNameInactive =
                            FitnessAppOnboardingPageElement.FITNESS_APP_ONBOARDING_PERMISSION_BUTTON
                        it.permission = permission
                        it.setOnPreferenceChangeListener { _, newValue ->
                            val checked = newValue as Boolean
                            viewModel.updatePermission(permission, checked)
                            true
                        }
                    }
                category.addPreference(preference)
            }
        readPermissionCategory.apply { isVisible = (preferenceCount != 0) }
        writePermissionCategory.apply { isVisible = (preferenceCount != 0) }
    }
}
