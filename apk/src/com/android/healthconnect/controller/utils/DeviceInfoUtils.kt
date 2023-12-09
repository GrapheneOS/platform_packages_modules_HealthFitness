package com.android.healthconnect.controller.utils

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.ext.PackageId
import android.health.connect.common.DeviceUtils
import android.health.connect.common.DeviceUtilsImpl
import android.net.Uri
import android.os.Build
import android.text.TextUtils
import android.util.Log
import androidx.fragment.app.FragmentActivity
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.permissions.shared.HelpAndFeedbackFragment.Companion.FEEDBACK_INTENT_RESULT_CODE
import com.android.healthconnect.controller.permissions.shared.HelpAndFeedbackFragment.Companion.USER_INITIATED_FEEDBACK_BUCKET_ID
import com.android.settingslib.HelpUtils
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

interface DeviceInfoUtils {

    fun isSendFeedbackAvailable(context: Context): Boolean

    fun isPlayStoreAvailable(context: Context): Boolean

    fun openHCGetStartedLink(activity: FragmentActivity)

    fun openHealthFitnessPermissionsLearnMoreLink(activity: FragmentActivity)

    fun openHCBackupAndRestoreLink(activity: FragmentActivity)

    fun openHCManageDataLink(activity: FragmentActivity)

    fun openHCLearnMoreLink(activity: FragmentActivity)

    fun openHCIntegrationLink(activity: FragmentActivity)

    fun openSendFeedbackActivity(activity: FragmentActivity)

    fun isIntentHandlerAvailable(context: Context, intent: Intent): Boolean
}

class DeviceInfoUtilsImpl @Inject constructor() : DeviceInfoUtils {

    companion object {
        private val TAG = "DeviceInfoUtils"
    }

    override fun isSendFeedbackAvailable(context: Context): Boolean {
        return isIntentHandlerAvailable(context, Intent(Intent.ACTION_BUG_REPORT))
    }

    override fun isPlayStoreAvailable(context: Context): Boolean {
        val playStorePackageName = context.resources?.getString(R.string.playstore_collection_url)
        val vendingPackageName = context.resources?.getString(R.string.playstore_package_name)
        if (TextUtils.isEmpty(playStorePackageName) || playStorePackageName == null) {
            // Package name not configured. Return.
            return false
        }
        if (!isIntentHandlerAvailable(
            context,
            Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse(playStorePackageName)
                setPackage(vendingPackageName)
            })) {
            return false
        }

        val pm = context.packageManager
        try {
            val ai = pm.getApplicationInfo(playStorePackageName, 0)
            return ai.ext().packageId == PackageId.PLAY_STORE
        } catch (e: PackageManager.NameNotFoundException) {
            return false
        }
    }

    override fun openHCGetStartedLink(activity: FragmentActivity) {
        openHealthConnectHelpCenterLink(activity, R.string.hc_get_started_link)
    }

    override fun openHCBackupAndRestoreLink(activity: FragmentActivity) {
        openHealthConnectHelpCenterLink(activity, R.string.hc_backup_and_restore_link)
    }

    override fun openHCLearnMoreLink(activity: FragmentActivity) {
        openHealthConnectHelpCenterLink(activity, R.string.hc_learn_more_link)
    }

    override fun openHCIntegrationLink(activity: FragmentActivity) {
        openHealthConnectHelpCenterLink(activity, R.string.hc_integration_link)
    }

    override fun openHCManageDataLink(activity: FragmentActivity) {
        openHealthConnectHelpCenterLink(activity, R.string.hc_manage_your_data_link)
    }

    override fun openHealthFitnessPermissionsLearnMoreLink(activity: FragmentActivity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            openHealthConnectHelpCenterLink(
                activity,
                R.string.health_fitness_permissions_learn_more_link,
            )
        } else {
            Log.e(
                TAG,
                "attempting to open health fitness permissions URL on Build ${Build.VERSION.SDK_INT}",
            )
        }
    }

    private fun openHealthConnectHelpCenterLink(activity: FragmentActivity, resourceId: Int) {
        val helpUrlString = activity.getString(resourceId)
        val fullUri = HelpUtils.uriWithAddedParameters(activity, Uri.parse(helpUrlString))
        val intent =
            Intent(Intent.ACTION_VIEW, fullUri).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            }
        try {
            activity.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.e(TAG, "Unable to open help center URL.", e)
        }
    }

    override fun openSendFeedbackActivity(activity: FragmentActivity) {
        val intent = Intent(Intent.ACTION_BUG_REPORT)
        intent.putExtra("category_tag", USER_INITIATED_FEEDBACK_BUCKET_ID)
        activity.startActivityForResult(intent, FEEDBACK_INTENT_RESULT_CODE)
    }

    override fun isIntentHandlerAvailable(context: Context, intent: Intent): Boolean {
        val packageManager = context.packageManager
        if (intent.resolveActivity(packageManager) != null) {
            return true
        }
        return false
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DeviceInfoUtilsEntryPoint {
    fun deviceInfoUtils(): DeviceInfoUtils

    fun deviceUtils(): DeviceUtils
}

@Module
@InstallIn(SingletonComponent::class)
interface DeviceInfoUtilsModule {
    @Binds fun bindDeviceInfoUtils(impl: DeviceInfoUtilsImpl): DeviceInfoUtils

    companion object {
        @Provides
        fun providesDeviceUtils(): DeviceUtils {
            return DeviceUtilsImpl()
        }
    }
}
