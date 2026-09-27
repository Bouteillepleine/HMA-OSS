package org.frknkrc44.hma_oss.zygote.hook

import android.content.pm.PackageInstaller
import android.os.Build
import androidx.annotation.RequiresApi
import icu.nullptr.hidemyapplist.common.Constants.VENDING_PACKAGE_NAME

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class InstallerHookTarget34 : InstallerHookTarget33() {
    override val TAG = "InstallerHookTarget34"

    override val fakeSystemPackageInstallSourceInfo: Any? by lazy {
        newInstallSourceInfo(
            6,
            null,
            null,
            null,
            null,
            null,
            PackageInstaller.PACKAGE_SOURCE_UNSPECIFIED,
        )
    }

    override val fakeUserPackageInstallSourceInfo: Any? by lazy {
        newInstallSourceInfo(
            6,
            VENDING_PACKAGE_NAME,
            psPackageInfo?.signingInfo,
            VENDING_PACKAGE_NAME,
            VENDING_PACKAGE_NAME,
            VENDING_PACKAGE_NAME,
            PackageInstaller.PACKAGE_SOURCE_STORE,
        )
    }
}
