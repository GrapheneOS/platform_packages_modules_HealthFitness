/*
 * Copyright (C) 2026 The Android Open Source Project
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

package android.health.connect;

/**
 * A data class summarizing metadata for an app that should be managed by Health Connect.
 *
 * @param packageName the package name of the app
 * @param isSystem whether the app is a system app
 * @param isHealthDataContributor whether the app is contributing health data
 * @param healthPermissionStatus the health permission status of the app
 * @hide
 */
public record HealthApp(
        String packageName,
        boolean isSystem,
        boolean isHealthDataContributor,
        HealthPermissionStatus healthPermissionStatus) {

    /**
     * A data class summarizing health permission statuses for an app.
     *
     * @hide
     */
    public record HealthPermissionStatus(
            @HealthPermissions.PermissionStatus int fitnessStatus,
            @HealthPermissions.PermissionStatus int medicalStatus,
            @HealthPermissions.PermissionStatus int additionalStatus,
            @HealthPermissions.PermissionStatus int legacyStatus) {}
}
