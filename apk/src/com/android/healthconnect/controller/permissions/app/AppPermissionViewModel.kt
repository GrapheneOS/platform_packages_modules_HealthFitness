/**
 * Copyright (C) 2022 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */
package com.android.healthconnect.controller.permissions.app

import android.content.Context
import android.health.connect.HealthPermissions
import android.health.connect.common.DeviceUtils
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.healthconnect.controller.permissions.additionalaccess.api.ILoadExerciseRoutePermissionUseCase
import com.android.healthconnect.controller.permissions.additionalaccess.api.PermissionUiState.ALWAYS_ALLOW
import com.android.healthconnect.controller.permissions.api.GrantHealthPermissionUseCase
import com.android.healthconnect.controller.permissions.api.GrantHealthPermissionsInput
import com.android.healthconnect.controller.permissions.api.IGetGrantedHealthPermissionsUseCase
import com.android.healthconnect.controller.permissions.api.IGrantHealthPermissionsUseCase
import com.android.healthconnect.controller.permissions.api.IIsBodySensorSplitPermissionAppUseCase
import com.android.healthconnect.controller.permissions.api.IRevokeHealthPermissionsUseCase
import com.android.healthconnect.controller.permissions.api.LoadAccessDateUseCase
import com.android.healthconnect.controller.permissions.api.RevokeAllHealthPermissionsUseCase
import com.android.healthconnect.controller.permissions.api.RevokeHealthPermissionUseCase
import com.android.healthconnect.controller.permissions.api.RevokeHealthPermissionsInput
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.HealthPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.AdditionalPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission.Companion.fromPermissionString
import com.android.healthconnect.controller.permissions.data.HealthPermission.MedicalPermission
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.permissions.data.PermissionsAccessType
import com.android.healthconnect.controller.permissions.request.PermissionGroupKey
import com.android.healthconnect.controller.selectabledeletion.DeletionType.DeleteAppData
import com.android.healthconnect.controller.selectabledeletion.api.DeleteAppDataUseCase
import com.android.healthconnect.controller.selectabledeletion.api.IDeleteAppDataUseCase
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.shared.usecase.IoDispatcher
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
import com.android.healthfitness.beta.Flags.deviceUtilsProfileFix
import com.android.healthfitness.flags.AconfigFlagHelper
import com.android.healthfitness.flags.Flags
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** View model for {@link FitnessAppFragment} and {SettingsManageAppPermissionsFragment} . */
@HiltViewModel
class AppPermissionViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val appInfoReader: AppInfoReader,
    private val loadAppPermissionsStatusUseCase: LoadAppPermissionsStatusUseCase,
    private val grantPermissionsStatusUseCase: GrantHealthPermissionUseCase,
    private val revokePermissionsStatusUseCase: RevokeHealthPermissionUseCase,
    private val grantHealthPermissionsUseCase: IGrantHealthPermissionsUseCase,
    private val revokeHealthPermissionsUseCase: IRevokeHealthPermissionsUseCase,
    private val revokeAllHealthPermissionsUseCase: RevokeAllHealthPermissionsUseCase,
    private val deleteAppDataUseCase: IDeleteAppDataUseCase,
    private val loadAccessDateUseCase: LoadAccessDateUseCase,
    private val loadGrantedHealthPermissionsUseCase: IGetGrantedHealthPermissionsUseCase,
    private val loadExerciseRoutePermissionUseCase: ILoadExerciseRoutePermissionUseCase,
    private val isBodySensorSplitPermissionAppUseCase: IIsBodySensorSplitPermissionAppUseCase,
    private val healthPermissionReader: HealthPermissionReader,
    private val deviceUtils: DeviceUtils,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    companion object {
        private const val TAG = "AppPermissionViewModel"
    }

    private val _fitnessPermissions = MutableLiveData<List<FitnessPermission>>(emptyList())
    val fitnessPermissions: LiveData<List<FitnessPermission>>
        get() = _fitnessPermissions

    private val _grantedFitnessPermissions = MutableLiveData<Set<FitnessPermission>>(emptySet())
    val grantedFitnessPermissions: LiveData<Set<FitnessPermission>>
        get() = _grantedFitnessPermissions

    val allFitnessPermissionsGranted =
        MediatorLiveData(false).apply {
            addSource(_fitnessPermissions) {
                postValue(
                    isAllFitnessPermissionsGranted(fitnessPermissions, grantedFitnessPermissions)
                )
            }
            addSource(_grantedFitnessPermissions) {
                postValue(
                    isAllFitnessPermissionsGranted(fitnessPermissions, grantedFitnessPermissions)
                )
            }
        }

    val atLeastOneFitnessPermissionGranted =
        MediatorLiveData(false).apply {
            addSource(_grantedFitnessPermissions) { grantedPermissions ->
                postValue(grantedPermissions.isNotEmpty())
            }
        }

    private val _medicalPermissions = MutableLiveData<List<MedicalPermission>>(emptyList())
    val medicalPermissions: LiveData<List<MedicalPermission>>
        get() = _medicalPermissions

    private val _grantedMedicalPermissions = MutableLiveData<Set<MedicalPermission>>(emptySet())
    val grantedMedicalPermissions: LiveData<Set<MedicalPermission>>
        get() = _grantedMedicalPermissions

    private var _additionalPermissions = MutableLiveData<List<AdditionalPermission>>(emptyList())
    val additionalPermissions: LiveData<List<AdditionalPermission>>
        get() = _additionalPermissions

    private var _grantedAdditionalPermissions =
        MutableLiveData<Set<AdditionalPermission>>(emptySet())

    @VisibleForTesting
    val grantedAdditionalPermissions: LiveData<Set<AdditionalPermission>>
        get() = _grantedAdditionalPermissions

    val allMedicalPermissionsGranted =
        MediatorLiveData(false).apply {
            addSource(_medicalPermissions) {
                postValue(
                    isAllMedicalPermissionsGranted(medicalPermissions, grantedMedicalPermissions)
                )
            }
            addSource(_grantedMedicalPermissions) {
                postValue(
                    isAllMedicalPermissionsGranted(medicalPermissions, grantedMedicalPermissions)
                )
            }
        }

    val atLeastOneMedicalPermissionGranted =
        MediatorLiveData(false).apply {
            addSource(_grantedMedicalPermissions) { grantedPermissions ->
                postValue(grantedPermissions.isNotEmpty())
            }
        }

    val atLeastOneHealthPermissionGranted =
        MediatorLiveData(false).apply {
            addSource(atLeastOneFitnessPermissionGranted) { value ->
                this.value = value || atLeastOneMedicalPermissionGranted.value ?: false
            }
            addSource(atLeastOneMedicalPermissionGranted) { value ->
                this.value = value || atLeastOneFitnessPermissionGranted.value ?: false
            }
        }

    private val _expandedDataCategoryPreferenceKeys = MutableLiveData<Set<String>>(emptySet())

    val expandedDataCategoryPreferenceKeys: LiveData<Set<String>>
        get() = _expandedDataCategoryPreferenceKeys

    private fun atLeastOneMedicalReadPermissionGranted(): Boolean =
        _grantedMedicalPermissions.value
            .orEmpty()
            .filterNot { perm ->
                perm.medicalPermissionType == MedicalPermissionType.ALL_MEDICAL_DATA
            }
            .isNotEmpty()

    private fun atLeastOneFitnessReadPermissionGranted(): Boolean =
        _grantedFitnessPermissions.value.orEmpty().any { perm ->
            perm.permissionsAccessType == PermissionsAccessType.READ
        }

    fun revokeFitnessShouldIncludeBackground(): Boolean =
        _additionalPermissions.value
            .orEmpty()
            .contains(AdditionalPermission.READ_HEALTH_DATA_IN_BACKGROUND) &&
            atLeastOneFitnessReadPermissionGranted() &&
            !atLeastOneMedicalReadPermissionGranted()

    fun revokeFitnessShouldIncludePastData(): Boolean =
        _additionalPermissions.value
            .orEmpty()
            .contains(AdditionalPermission.READ_HEALTH_DATA_HISTORY) &&
            atLeastOneFitnessReadPermissionGranted() &&
            !atLeastOneMedicalReadPermissionGranted()

    fun revokeMedicalShouldIncludeBackground(): Boolean =
        _additionalPermissions.value
            .orEmpty()
            .contains(AdditionalPermission.READ_HEALTH_DATA_IN_BACKGROUND) &&
            atLeastOneMedicalReadPermissionGranted() &&
            !atLeastOneFitnessReadPermissionGranted()

    fun revokeMedicalShouldIncludePastData(): Boolean =
        _additionalPermissions.value
            .orEmpty()
            .contains(AdditionalPermission.READ_HEALTH_DATA_HISTORY) &&
            atLeastOneMedicalReadPermissionGranted() &&
            !atLeastOneFitnessReadPermissionGranted()

    fun revokeAllShouldIncludeBackground(): Boolean =
        _additionalPermissions.value
            .orEmpty()
            .contains(AdditionalPermission.READ_HEALTH_DATA_IN_BACKGROUND)

    fun revokeAllShouldIncludePastData(): Boolean =
        _additionalPermissions.value
            .orEmpty()
            .contains(AdditionalPermission.READ_HEALTH_DATA_HISTORY)

    private val _appInfo = MutableLiveData<AppMetadata>()
    val appInfo: LiveData<AppMetadata>
        get() = _appInfo

    private val _revokeAllHealthPermissionsState =
        MutableLiveData<RevokeAllState>(RevokeAllState.NotStarted)
    val revokeAllHealthPermissionsState: LiveData<RevokeAllState>
        get() = _revokeAllHealthPermissionsState

    private var healthPermissionsList: List<HealthPermissionStatus> = listOf()

    /**
     * Flag to prevent {@link SettingManageAppPermissionsFragment} from reloading the granted
     * permissions on orientation change
     */
    private var shouldLoadGrantedPermissions = true

    private val _showDisableExerciseRouteEvent = MutableLiveData(false)
    val showDisableExerciseRouteEvent =
        MediatorLiveData(DisableExerciseRouteDialogEvent()).apply {
            addSource(_showDisableExerciseRouteEvent) {
                postValue(
                    DisableExerciseRouteDialogEvent(
                        shouldShowDialog = _showDisableExerciseRouteEvent.value ?: false,
                        appName = _appInfo.value?.appName ?: "",
                    )
                )
            }
            addSource(_appInfo) {
                postValue(
                    DisableExerciseRouteDialogEvent(
                        shouldShowDialog = _showDisableExerciseRouteEvent.value ?: false,
                        appName = _appInfo.value?.appName ?: "",
                    )
                )
            }
        }

    private val _lastReadPermissionDisconnected = MutableLiveData(false)
    val lastReadPermissionDisconnected: LiveData<Boolean>
        get() = _lastReadPermissionDisconnected

    fun loadPermissionsForPackage(packageName: String) {
        // clear app permissions
        _fitnessPermissions.postValue(emptyList())
        _grantedFitnessPermissions.postValue(emptySet())
        _medicalPermissions.postValue(emptyList())
        _grantedMedicalPermissions.postValue(emptySet())
        _additionalPermissions.postValue(emptyList())
        _grantedAdditionalPermissions.postValue(emptySet())

        viewModelScope.launch { _appInfo.postValue(appInfoReader.getAppMetadata(packageName)) }

        viewModelScope.launch {
            if (isPackageSupported(packageName)) {
                loadAllPermissions(packageName)
            } else {
                // we only load granted permissions for not supported apps to allow users to revoke
                // these permissions.
                loadGrantedPermissionsForPackage(packageName)
            }
        }
    }

    private suspend fun loadAllPermissions(packageName: String) {
        healthPermissionsList = loadAppPermissionsStatusUseCase.invoke(packageName)
        // On devices that support permissions only, like Wear devices, there are only a subset
        // of permissions supported.
        val onlySupportsSystemHealthPermissions =
            if (deviceUtilsProfileFix()) {
                deviceUtils.areOnlyHealthPermissionsAvailable(context)
            } else {
                deviceUtils.isWearPermissionsMode(context)
            }
        if (onlySupportsSystemHealthPermissions) {
            val allowedPermissionsToRequest: Set<String> =
                healthPermissionReader.getSystemHealthPermissions().toMutableSet().also {
                    it.add(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND)
                }

            healthPermissionsList = healthPermissionsList.filter {
                val healthPermissionStr: String = it.healthPermission.toString()
                allowedPermissionsToRequest.contains(healthPermissionStr)
            }
        }

        _fitnessPermissions.postValue(
            healthPermissionsList.map { it.healthPermission }.filterIsInstance<FitnessPermission>()
        )
        _grantedFitnessPermissions.postValue(
            healthPermissionsList
                .filter { it.isGranted }
                .map { it.healthPermission }
                .filterIsInstance<FitnessPermission>()
                .toSet()
        )
        _medicalPermissions.postValue(
            healthPermissionsList.map { it.healthPermission }.filterIsInstance<MedicalPermission>()
        )
        _grantedMedicalPermissions.postValue(
            healthPermissionsList
                .filter { it.isGranted }
                .map { it.healthPermission }
                .filterIsInstance<MedicalPermission>()
                .toSet()
        )
        // invalid additional permissions filtered in the useCase
        _additionalPermissions.postValue(
            healthPermissionsList
                .map { it.healthPermission }
                .filterIsInstance<AdditionalPermission>()
        )
        _grantedAdditionalPermissions.postValue(
            healthPermissionsList
                .filter { it.isGranted }
                .map { it.healthPermission }
                .filterIsInstance<AdditionalPermission>()
                .toSet()
        )
    }

    private suspend fun loadGrantedPermissionsForPackage(packageName: String) {
        // Only reload the status the first time this method is called
        if (!shouldLoadGrantedPermissions) return

        var grantedPermissions =
            loadAppPermissionsStatusUseCase.invoke(packageName).filter { it.isGranted }
        val onlySupportsSystemHealthPermissions =
            if (deviceUtilsProfileFix()) {
                deviceUtils.areOnlyHealthPermissionsAvailable(context)
            } else {
                deviceUtils.isWearPermissionsMode(context)
            }
        if (onlySupportsSystemHealthPermissions) {
            val allowedPermissionsToRequest: Set<String> =
                healthPermissionReader.getSystemHealthPermissions().toMutableSet().also {
                    it.add(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND)
                }
            grantedPermissions = grantedPermissions.filter {
                val healthPermissionStr: String = it.healthPermission.toString()
                allowedPermissionsToRequest.contains(healthPermissionStr)
            }
        }

        healthPermissionsList = grantedPermissions

        // Only show app permissions that are granted
        _fitnessPermissions.postValue(
            grantedPermissions.map { it.healthPermission }.filterIsInstance<FitnessPermission>()
        )
        _grantedFitnessPermissions.postValue(
            grantedPermissions
                .map { it.healthPermission }
                .filterIsInstance<FitnessPermission>()
                .toSet()
        )
        _medicalPermissions.postValue(
            grantedPermissions.map { it.healthPermission }.filterIsInstance<MedicalPermission>()
        )
        _grantedMedicalPermissions.postValue(
            grantedPermissions
                .map { it.healthPermission }
                .filterIsInstance<MedicalPermission>()
                .toSet()
        )

        _grantedAdditionalPermissions.postValue(
            grantedPermissions
                .map { it.healthPermission }
                .filterIsInstance<AdditionalPermission>()
                .toSet()
        )
        shouldLoadGrantedPermissions = false
    }

    fun loadAccessDate(packageName: String): Instant? {
        return loadAccessDateUseCase.invoke(packageName)
    }

    /** Mark dropdown for given [android.health.connect.HealthDataCategory] expanded or collapsed */
    fun updateDataCategoryPreferenceKey(key: PermissionGroupKey, isExpanded: Boolean) {
        val currentKeys = _expandedDataCategoryPreferenceKeys.value.orEmpty().toMutableSet()
        if (isExpanded) {
            currentKeys.add(key.toString())
        } else {
            currentKeys.remove(key.toString())
        }
        _expandedDataCategoryPreferenceKeys.value = currentKeys.toSet()
    }

    fun updatePermissions(
        packageName: String,
        permissions: List<FitnessPermission>,
        grant: Boolean,
    ): Boolean {
        val readExercisePermission =
            FitnessPermission(FitnessPermissionType.EXERCISE, PermissionsAccessType.READ)
        try {
            if (grant) {
                grantPermissions(packageName, permissions)
            } else {
                if (
                    permissions.contains(readExercisePermission) &&
                        shouldDisplayExerciseRouteDialog(packageName, readExercisePermission)
                ) {
                    _showDisableExerciseRouteEvent.postValue(true)
                    // Revoke all permissions except Read Exercise as it will be revoked depending
                    // on the user action in the dialog.
                    revokeFitnessPermissions(
                        permissions.filter { it != readExercisePermission },
                        packageName,
                    )
                } else {
                    revokeFitnessPermissions(permissions, packageName)
                }
            }
            return true
        } catch (ex: Exception) {
            Log.e(TAG, "Failed to update fitness permissions!", ex)
        }
        return false
    }

    fun updatePermission(
        packageName: String,
        fitnessPermission: FitnessPermission,
        grant: Boolean,
    ): Boolean {
        try {
            if (grant) {
                grantPermissions(packageName, listOf(fitnessPermission))
            } else {
                if (shouldDisplayExerciseRouteDialog(packageName, fitnessPermission)) {
                    _showDisableExerciseRouteEvent.postValue(true)
                } else {
                    revokeFitnessPermissions(listOf(fitnessPermission), packageName)
                }
            }
            return true
        } catch (ex: Exception) {
            Log.e(TAG, "Failed to update fitness permission!", ex)
        }
        return false
    }

    suspend fun updateFitnessPermissions(
        packageName: String,
        permissions: List<FitnessPermission>,
        grant: Boolean,
    ): Boolean {
        val readExercisePermission =
            FitnessPermission(FitnessPermissionType.EXERCISE, PermissionsAccessType.READ)
        return if (grant) {
            grantPermissions(_grantedFitnessPermissions, packageName, permissions)
        } else {
            if (
                permissions.contains(readExercisePermission) &&
                    shouldDisplayExerciseRouteDialog(packageName, readExercisePermission)
            ) {
                _showDisableExerciseRouteEvent.postValue(true)
                // Revoke all permissions except Read Exercise as it will be revoked depending
                // on the user action in the dialog.
                revokePermissionsAndMaybeAdditional(
                    _grantedFitnessPermissions,
                    packageName,
                    permissions.filter { it != readExercisePermission },
                )
            } else {
                revokePermissionsAndMaybeAdditional(
                    _grantedFitnessPermissions,
                    packageName,
                    permissions,
                )
            }
        }
    }

    /**
     * Helper function for {@code DisableExerciseRoutePermissionDialog} which does not have access
     * to lifeCycleScope and should not need to know about viewModelScope. Use {@code
     * updateFitnessPermissions} anywhere else instead.
     */
    fun updateFitnessPermissionsAsync(
        packageName: String,
        permissions: List<FitnessPermission>,
        grant: Boolean,
    ) {
        viewModelScope.launch { updateFitnessPermissions(packageName, permissions, grant) }
    }

    fun updateAdditionalPermission(
        packageName: String,
        additionalPermission: AdditionalPermission,
        grant: Boolean,
    ): Boolean {
        try {
            val grantedPermissions = _grantedAdditionalPermissions.value.orEmpty().toMutableSet()
            if (grant) {
                grantPermissionsStatusUseCase.invoke(packageName, additionalPermission.toString())
                grantedPermissions.add(additionalPermission)
            } else {
                revokePermissionsStatusUseCase.invoke(packageName, additionalPermission.toString())
                grantedPermissions.remove(additionalPermission)
            }
            _grantedAdditionalPermissions.postValue(grantedPermissions)
            return true
        } catch (ex: Exception) {
            Log.e(TAG, "Failed to update additional permission!", ex)
        }
        return false
    }

    suspend fun updateAdditionalPermissions(
        packageName: String,
        additionalPermissions: List<AdditionalPermission>,
        grant: Boolean,
    ): Boolean {
        return if (grant) {
            grantPermissions(_grantedAdditionalPermissions, packageName, additionalPermissions)
        } else {
            val revokedPermissions =
                revokePermissionsUnchecked(
                    _grantedAdditionalPermissions,
                    packageName,
                    additionalPermissions,
                )
            additionalPermissions.all { revokedPermissions.contains(it) }
        }
    }

    fun updatePermission(
        packageName: String,
        medicalPermission: MedicalPermission,
        grant: Boolean,
    ): Boolean {
        try {
            if (grant) {
                grantPermissions(packageName, medicalPermission)
            } else {
                revokeMedicalPermission(medicalPermission, packageName)
            }

            return true
        } catch (ex: Exception) {
            Log.e(TAG, "Failed to update medical permission!", ex)
        }
        return false
    }

    suspend fun updateMedicalPermissions(
        packageName: String,
        medicalPermissions: List<MedicalPermission>,
        grant: Boolean,
    ): Boolean {
        return if (grant) {
            grantPermissions(_grantedMedicalPermissions, packageName, medicalPermissions)
        } else {
            revokePermissionsAndMaybeAdditional(
                _grantedMedicalPermissions,
                packageName,
                medicalPermissions,
            )
        }
    }

    fun grantAllFitnessPermissions(packageName: String): Boolean {
        try {
            _fitnessPermissions.value?.forEach {
                grantPermissionsStatusUseCase.invoke(packageName, it.toString())
            }
            val grantedFitnessPermissions =
                _grantedFitnessPermissions.value.orEmpty().toMutableSet()
            grantedFitnessPermissions.addAll(_fitnessPermissions.value.orEmpty())
            _grantedFitnessPermissions.postValue(grantedFitnessPermissions)

            return true
        } catch (ex: Exception) {
            Log.e(TAG, "Failed to update fitness permissions!", ex)
        }
        return false
    }

    suspend fun grantAllFitness(packageName: String): Boolean {
        return grantPermissions(
            _grantedFitnessPermissions,
            packageName,
            _fitnessPermissions.value.orEmpty(),
        )
    }

    fun grantAllMedicalPermissions(packageName: String): Boolean {
        try {
            _medicalPermissions.value?.forEach {
                grantPermissionsStatusUseCase.invoke(packageName, it.toString())
            }
            val grantedMedicalPermissions =
                _grantedMedicalPermissions.value.orEmpty().toMutableSet()
            grantedMedicalPermissions.addAll(_medicalPermissions.value.orEmpty())
            _grantedMedicalPermissions.postValue(grantedMedicalPermissions)
            return true
        } catch (ex: Exception) {
            Log.e(TAG, "Failed to update medical permissions!", ex)
        }
        return false
    }

    suspend fun grantAllMedical(packageName: String): Boolean {
        return grantPermissions(
            _grantedMedicalPermissions,
            packageName,
            _medicalPermissions.value.orEmpty(),
        )
    }

    fun revokeAllHealthPermissions(packageName: String): Boolean {
        // TODO (b/325729045) if there is an error within the coroutine scope
        // it will not be caught by this statement in tests. Consider using LiveData instead
        try {
            viewModelScope.launch(ioDispatcher) {
                _revokeAllHealthPermissionsState.postValue(RevokeAllState.Loading)
                revokeAllHealthPermissionsUseCase.invoke(packageName)
                if (isPackageSupported(packageName)) {
                    loadPermissionsForPackage(packageName)
                }
                _revokeAllHealthPermissionsState.postValue(RevokeAllState.Updated)
                _grantedFitnessPermissions.postValue(emptySet())
                _grantedMedicalPermissions.postValue(emptySet())
                _grantedAdditionalPermissions.postValue(emptySet())
            }
            return true
        } catch (ex: Exception) {
            Log.e(TAG, "Failed to update permissions!", ex)
        }
        return false
    }

    fun revokeAllFitnessAndMaybeAdditionalPermissions(packageName: String): Boolean {
        try {
            viewModelScope.launch(ioDispatcher) {
                _revokeAllHealthPermissionsState.postValue(RevokeAllState.Loading)
                _fitnessPermissions.value?.forEach {
                    revokePermissionsStatusUseCase.invoke(packageName, it.toString())
                }
                if (!atLeastOneMedicalReadPermissionGranted()) {
                    _grantedAdditionalPermissions.value?.forEach {
                        revokePermissionsStatusUseCase.invoke(packageName, it.additionalPermission)
                    }
                    _grantedAdditionalPermissions.postValue(emptySet())
                }
                _revokeAllHealthPermissionsState.postValue(RevokeAllState.Updated)
                _grantedFitnessPermissions.postValue(emptySet())
            }
            return true
        } catch (ex: Exception) {
            Log.e(TAG, "Failed to revoke fitness permissions!", ex)
        }
        return false
    }

    suspend fun revokeAllFitnessAndMaybeAdditional(packageName: String): Boolean {
        _revokeAllHealthPermissionsState.postValue(RevokeAllState.Loading)
        val allRevoked =
            revokePermissionsAndMaybeAdditional(
                _grantedFitnessPermissions,
                packageName,
                _fitnessPermissions.value.orEmpty(),
            )
        _revokeAllHealthPermissionsState.postValue(RevokeAllState.Updated)

        return allRevoked
    }

    fun revokeAllMedicalAndMaybeAdditionalPermissions(packageName: String): Boolean {
        try {
            viewModelScope.launch(ioDispatcher) {
                _revokeAllHealthPermissionsState.postValue(RevokeAllState.Loading)
                _medicalPermissions.value?.forEach {
                    revokePermissionsStatusUseCase.invoke(packageName, it.toString())
                }
                if (!atLeastOneFitnessReadPermissionGranted()) {
                    _grantedAdditionalPermissions.value?.forEach {
                        revokePermissionsStatusUseCase.invoke(packageName, it.additionalPermission)
                    }
                    _grantedAdditionalPermissions.postValue(emptySet())
                }
                _revokeAllHealthPermissionsState.postValue(RevokeAllState.Updated)
                _grantedMedicalPermissions.postValue(emptySet())
            }
            return true
        } catch (ex: Exception) {
            Log.e(TAG, "Failed to revoke medical permissions!", ex)
        }
        return false
    }

    suspend fun revokeAllMedicalAndMaybeAdditional(packageName: String): Boolean {
        _revokeAllHealthPermissionsState.postValue(RevokeAllState.Loading)
        val allRevoked =
            revokePermissionsAndMaybeAdditional(
                _grantedMedicalPermissions,
                packageName,
                _medicalPermissions.value.orEmpty(),
            )
        _revokeAllHealthPermissionsState.postValue(RevokeAllState.Updated)

        return allRevoked
    }

    fun deleteAppData(packageName: String, appName: String) {
        newDeleteAppData(packageName, appName)
    }

    fun disableExerciseRoutePermission(packageName: String) {
        if (Flags.healthPermissionReaderImprovements()) {
            viewModelScope.launch(ioDispatcher) {
                revokePermissionsAndMaybeAdditional(
                    _grantedFitnessPermissions,
                    packageName,
                    listOf(fromPermissionString(HealthPermissions.READ_EXERCISE)),
                )

                if (!isExerciseRoutePermissionAlwaysAllow(packageName)) return@launch

                revokePermissionsUnchecked(
                    _grantedAdditionalPermissions,
                    packageName,
                    listOf(
                        AdditionalPermission.fromPermissionString(
                            HealthPermissions.READ_EXERCISE_ROUTES
                        )
                    ),
                )
            }
        } else {
            revokeFitnessPermissions(
                listOf(fromPermissionString(HealthPermissions.READ_EXERCISE)),
                packageName,
            )
            // the revokePermission call will automatically revoke all additional permissions
            // including Exercise Routes if the READ_EXERCISE permission is the last READ permission
            if (isExerciseRoutePermissionAlwaysAllow(packageName)) {
                revokePermissionsStatusUseCase(packageName, HealthPermissions.READ_EXERCISE_ROUTES)
            }
        }
    }

    fun markLastReadShown() {
        _lastReadPermissionDisconnected.postValue(false)
    }

    private fun grantPermissions(packageName: String, fitnessPermissions: List<FitnessPermission>) {
        val grantedPermissions = _grantedFitnessPermissions.value.orEmpty().toMutableSet()
        fitnessPermissions.forEach { fitnessPermission ->
            grantPermissionsStatusUseCase.invoke(packageName, fitnessPermission.toString())
        }
        grantedPermissions.addAll(fitnessPermissions)
        _grantedFitnessPermissions.postValue(grantedPermissions)
    }

    private fun grantPermissions(packageName: String, medicalPermission: MedicalPermission) {
        val grantedPermissions = _grantedMedicalPermissions.value.orEmpty().toMutableSet()
        grantPermissionsStatusUseCase.invoke(packageName, medicalPermission.toString())
        grantedPermissions.add(medicalPermission)
        _grantedMedicalPermissions.postValue(grantedPermissions)
    }

    private suspend fun <T : HealthPermission> grantPermissions(
        existingPermissions: MutableLiveData<Set<T>>,
        packageName: String,
        permissions: List<T>,
    ): Boolean {
        val result =
            grantHealthPermissionsUseCase.invoke(
                GrantHealthPermissionsInput(packageName, permissions.map { it.toString() })
            )

        when (result) {
            is UseCaseResults.Failed -> {
                Log.e(TAG, "Failed to grant permissions!", result.exception)
                return false
            }

            is UseCaseResults.Success -> {
                val grantedAllRequested = permissions.all { result.data.contains(it.toString()) }
                val granted = existingPermissions.value.orEmpty().toMutableSet()
                granted.addAll(permissions.filter { result.data.contains(it.toString()) })
                existingPermissions.postValue(granted)

                return grantedAllRequested
            }
        }
    }

    private fun revokeFitnessPermissions(
        fitnessPermissions: List<FitnessPermission>,
        packageName: String,
    ) {
        val grantedFitnessPermissions = _grantedFitnessPermissions.value.orEmpty().toMutableSet()
        val grantedMedicalPermissions = _grantedMedicalPermissions.value.orEmpty()

        val readPermissionsBeforeDisconnect =
            grantedFitnessPermissions.count { permission ->
                permission.permissionsAccessType == PermissionsAccessType.READ
            } +
                grantedMedicalPermissions.count { medicalPermission ->
                    medicalPermission.medicalPermissionType !=
                        MedicalPermissionType.ALL_MEDICAL_DATA
                }
        grantedFitnessPermissions.removeAll(fitnessPermissions)
        val readPermissionsAfterDisconnect =
            grantedFitnessPermissions.count { permission ->
                permission.permissionsAccessType == PermissionsAccessType.READ
            } +
                grantedMedicalPermissions.count { medicalPermission ->
                    medicalPermission.medicalPermissionType !=
                        MedicalPermissionType.ALL_MEDICAL_DATA
                }
        _grantedFitnessPermissions.postValue(grantedFitnessPermissions)

        val lastReadPermissionRevoked =
            _grantedAdditionalPermissions.value.orEmpty().isNotEmpty() &&
                (readPermissionsBeforeDisconnect > readPermissionsAfterDisconnect) &&
                readPermissionsAfterDisconnect == 0

        if (lastReadPermissionRevoked) {
            _grantedAdditionalPermissions.value.orEmpty().forEach { permission ->
                revokePermissionsStatusUseCase.invoke(packageName, permission.additionalPermission)
            }
            _grantedAdditionalPermissions.postValue(emptySet())
        }

        _lastReadPermissionDisconnected.postValue(lastReadPermissionRevoked)
        fitnessPermissions.forEach { fitnessPermission ->
            revokePermissionsStatusUseCase.invoke(packageName, fitnessPermission.toString())
        }
    }

    private fun revokeMedicalPermission(medicalPermission: MedicalPermission, packageName: String) {
        val grantedMedicalPermissions = _grantedMedicalPermissions.value.orEmpty().toMutableSet()
        val grantedFitnessPermissions = _grantedFitnessPermissions.value.orEmpty()

        val readPermissionsBeforeDisconnect =
            grantedFitnessPermissions.count { permission ->
                permission.permissionsAccessType == PermissionsAccessType.READ
            } +
                grantedMedicalPermissions.count { permission ->
                    permission.medicalPermissionType != MedicalPermissionType.ALL_MEDICAL_DATA
                }
        grantedMedicalPermissions.remove(medicalPermission)
        val readPermissionsAfterDisconnect =
            grantedFitnessPermissions.count { permission ->
                permission.permissionsAccessType == PermissionsAccessType.READ
            } +
                grantedMedicalPermissions.count { permission ->
                    permission.medicalPermissionType != MedicalPermissionType.ALL_MEDICAL_DATA
                }
        _grantedMedicalPermissions.postValue(grantedMedicalPermissions)

        val lastReadPermissionRevoked =
            _grantedAdditionalPermissions.value.orEmpty().isNotEmpty() &&
                (readPermissionsBeforeDisconnect > readPermissionsAfterDisconnect) &&
                readPermissionsAfterDisconnect == 0

        if (lastReadPermissionRevoked) {
            _grantedAdditionalPermissions.value.orEmpty().forEach { permission ->
                revokePermissionsStatusUseCase.invoke(packageName, permission.additionalPermission)
            }
        }

        _lastReadPermissionDisconnected.postValue(lastReadPermissionRevoked)
        revokePermissionsStatusUseCase.invoke(packageName, medicalPermission.toString())
    }

    private suspend fun <T : HealthPermission> revokePermissionsAndMaybeAdditional(
        existingPermissions: MutableLiveData<Set<T>>,
        packageName: String,
        permissions: List<T>,
    ): Boolean {
        val readPermissionsBeforeRevoke =
            countReadPermissions(_grantedFitnessPermissions.value.orEmpty()) +
                countReadPermissions(_grantedMedicalPermissions.value.orEmpty())

        val revokedPermissions =
            revokePermissionsUnchecked(existingPermissions, packageName, permissions)
        var revokeAllSuccessful = permissions.all { revokedPermissions.contains(it) }
        val revokedReadPermissionsCount = countReadPermissions(revokedPermissions.toSet())
        val readPermissionsAfterRevoke = readPermissionsBeforeRevoke - revokedReadPermissionsCount

        val lastReadPermissionRevoked =
            _grantedAdditionalPermissions.value.orEmpty().isNotEmpty() &&
                (readPermissionsBeforeRevoke > readPermissionsAfterRevoke) &&
                readPermissionsAfterRevoke == 0

        if (lastReadPermissionRevoked) {
            val allAdditionalPermissions = _grantedAdditionalPermissions.value.orEmpty().toList()
            val revokedAdditionalPermissions =
                revokePermissionsUnchecked(
                    _grantedAdditionalPermissions,
                    packageName,
                    allAdditionalPermissions,
                )
            revokeAllSuccessful =
                revokeAllSuccessful &&
                    allAdditionalPermissions.all { revokedAdditionalPermissions.contains(it) }
        }

        _lastReadPermissionDisconnected.postValue(lastReadPermissionRevoked)

        return revokeAllSuccessful
    }

    private suspend fun <T : HealthPermission> revokePermissionsUnchecked(
        existingPermissions: MutableLiveData<Set<T>>,
        packageName: String,
        permissions: List<T>,
    ): Set<T> {
        val result =
            revokeHealthPermissionsUseCase.invoke(
                RevokeHealthPermissionsInput(packageName, permissions.map { it.toString() })
            )

        when (result) {
            is UseCaseResults.Failed -> {
                Log.e(TAG, "Failed to revoke permissions!", result.exception)
                return emptySet()
            }

            is UseCaseResults.Success -> {
                val granted = existingPermissions.value.orEmpty().toMutableSet()
                val toRevoke = permissions.filter { result.data.contains(it.toString()) }
                granted.removeAll(toRevoke)
                existingPermissions.postValue(granted)

                return toRevoke.toSet()
            }
        }
    }

    private fun shouldDisplayExerciseRouteDialog(
        packageName: String,
        fitnessPermission: FitnessPermission,
    ): Boolean {
        val readExercisePermission =
            FitnessPermission(FitnessPermissionType.EXERCISE, PermissionsAccessType.READ)
        if (fitnessPermission != readExercisePermission) {
            return false
        }

        return isExerciseRoutePermissionAlwaysAllow(packageName)
    }

    private fun isExerciseRoutePermissionAlwaysAllow(packageName: String): Boolean = runBlocking {
        when (val exerciseRouteState = loadExerciseRoutePermissionUseCase(packageName)) {
            is UseCaseResults.Success -> {
                exerciseRouteState.data.exerciseRoutePermissionState == ALWAYS_ALLOW
            }

            else -> false
        }
    }

    private fun newDeleteAppData(packageName: String, appName: String) {
        viewModelScope.launch {
            val result =
                deleteAppDataUseCase.invoke(
                    DeleteAppDataUseCase.Input(
                        DeleteAppData(packageName, appName),
                        removePermissions = false,
                    )
                )
            if (result is UseCaseResults.Failed) {
                throw result.exception
            }
        }
    }

    suspend fun shouldNavigateToAppPermissionsFragment(packageName: String): Boolean {
        return isPackageSupported(packageName) || hasGrantedPermissions(packageName)
    }

    private fun hasGrantedPermissions(packageName: String): Boolean {
        return loadGrantedHealthPermissionsUseCase(packageName)
            .mapNotNull { permission ->
                try {
                    fromPermissionString(permission)
                } catch (e: IllegalArgumentException) {
                    null
                }
            }
            .isNotEmpty()
    }

    private fun isAllFitnessPermissionsGranted(
        permissionsListLiveData: LiveData<List<FitnessPermission>>,
        grantedPermissionsLiveData: LiveData<Set<FitnessPermission>>,
    ): Boolean {
        val permissionsList = permissionsListLiveData.value.orEmpty()
        val grantedPermissions = grantedPermissionsLiveData.value.orEmpty()
        return if (permissionsList.isEmpty() || grantedPermissions.isEmpty()) {
            false
        } else {
            permissionsList.size == grantedPermissions.size
        }
    }

    private fun isAllMedicalPermissionsGranted(
        permissionsListLiveData: LiveData<List<MedicalPermission>>,
        grantedPermissionsLiveData: LiveData<Set<MedicalPermission>>,
    ): Boolean {
        val permissionsList = permissionsListLiveData.value.orEmpty()
        val grantedPermissions = grantedPermissionsLiveData.value.orEmpty()
        return if (permissionsList.isEmpty() || grantedPermissions.isEmpty()) {
            false
        } else {
            permissionsList.size == grantedPermissions.size
        }
    }

    // TODO(b/495307791): Move definition to backend
    /** Returns True if the packageName meets the required conditions to use health permissions. */
    suspend fun isPackageSupported(packageName: String): Boolean {
        if (deviceUtils.isWearPermissionsMode(context)) {
            return true
        }

        if (isBodySensorSplitPermissionApp(packageName)) {
            return true
        }

        return healthPermissionReader.isRationaleIntentDeclared(packageName)
    }

    private suspend fun isBodySensorSplitPermissionApp(packageName: String): Boolean {
        return if (AconfigFlagHelper.isHealthPermissionReaderImprovementsEnabled()) {
            when (val result = isBodySensorSplitPermissionAppUseCase(packageName)) {
                is UseCaseResults.Success -> result.data
                is UseCaseResults.Failed -> {
                    Log.e(
                        TAG,
                        "Failed to confirm body sensor split permission status. Defaulting to false.",
                        result.exception,
                    )
                    return false
                }
            }
        } else {
            healthPermissionReader.isBodySensorSplitPermissionApp(packageName)
        }
    }

    fun hideExerciseRoutePermissionDialog() {
        _showDisableExerciseRouteEvent.postValue(false)
    }

    private fun <T : HealthPermission> countReadPermissions(permissions: Set<T>) =
        permissions.count { permission ->
            when (permission) {
                is FitnessPermission ->
                    permission.permissionsAccessType == PermissionsAccessType.READ
                is MedicalPermission ->
                    permission.medicalPermissionType != MedicalPermissionType.ALL_MEDICAL_DATA
                else -> false
            }
        }

    sealed class RevokeAllState {
        object NotStarted : RevokeAllState()

        object Loading : RevokeAllState()

        object Updated : RevokeAllState()
    }

    data class DisableExerciseRouteDialogEvent(
        val shouldShowDialog: Boolean = false,
        val appName: String = "",
    )
}
