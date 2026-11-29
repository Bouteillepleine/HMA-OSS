package org.frknkrc44.hma_oss.zygote.hook

import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import android.os.Process
import org.frknkrc44.hma_oss.zygote.util.CollectionUtils.firstWithType
import org.frknkrc44.hma_oss.zygote.util.ServiceUtils.getPackagesForUidLocal
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.dumpArgs
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getArgument
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.PERMISSION_MANAGER_SERVICE_CLASS

class PermissionManagerHook : PmsHookTargetBase() {
    override val TAG = "PermissionManagerHook"

    override fun load() {
        hooker.apply {
            hookBefore(
                PERMISSION_MANAGER_SERVICE_CLASS,
                "checkPermission",
            ) { methodName, frame, returnValue ->
                applyPackageHiding(
                    methodName,
                    returnValue,
                    {
                        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                            frame.getArgument(3) as? Int
                        } else {
                            Binder.getCallingUid()
                        }
                    },
                    {
                        val packageNameIndex = when (Build.VERSION.SDK_INT) {
                            Build.VERSION_CODES.Q, Build.VERSION_CODES.R -> 2
                            else -> 1
                        }

                        frame.getArgument(packageNameIndex) as? String
                    },
                    ::getPackagesForUidLocal,
                    PackageManager.PERMISSION_DENIED
                )
            }

            // ComputerEngine and Context.checkPermission both end up here
            hookBefore(
                PERMISSION_MANAGER_SERVICE_CLASS,
                "checkUidPermission",
            ) { methodName, frame, returnValue ->
                val args = frame.dumpArgs()
                val callingUid = if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                    args[4] as? Int
                } else {
                    Binder.getCallingUid()
                }

                applyPackageHiding(
                    methodName,
                    returnValue,
                    { callingUid },
                    {
                        val uid = args.firstWithType<Int>()
                        if (uid == callingUid || uid % 100_000 < Process.FIRST_APPLICATION_UID) {
                            null
                        } else {
                            getPackagesForUidLocal(pms, uid).firstOrNull()
                        }
                    },
                    ::getPackagesForUidLocal,
                    PackageManager.PERMISSION_DENIED
                )
            }
        }
    }
}
