package net.jwowk.clickupwidget.work

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

internal object Connectivity {
  /**
   * Whether the phone has a working connection. It asks about every network rather than the active one, because
   * Battery Saver hides that one from background apps. A VPN doesn't count: an always-on one stays up in airplane
   * mode.
   */
  @Suppress("DEPRECATION") // allNetworks: its replacement is a callback, too slow for a tap.
  fun hasInternet(context: Context): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return true
    return manager.allNetworks.any { network ->
      val can = manager.getNetworkCapabilities(network) ?: return@any false
      can.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        can.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
        can.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
    }
  }
}
