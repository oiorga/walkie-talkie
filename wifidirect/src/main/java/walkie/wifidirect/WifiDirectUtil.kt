package walkie.wifidirect

import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pInfo
import android.util.Log
import walkie.util.getInterfaceIpv4Address
import walkie.util.randomString


internal fun WifiP2pGroup.logD(tag: String = "WifiP2pGroup") {
    Log.d(
        tag,
        "WifiP2pGroup:" +
                "\n\tnetworkName: " + this.networkName +
                "\n\tisGroupOwner: " + this.isGroupOwner +
                "\n\tdeviceName: " + this.owner?.deviceName +
                "\n\tclientList: " + this.clientList +
                "\n\tpassphrase: " + this.passphrase +
                "\n\tinterface: " + this.`interface` + "/" + getInterfaceIpv4Address(this.`interface`!!)
    )
}

internal fun WifiP2pInfo.logD(tag: String = "WifiP2pInfo") {
    Log.d(
        tag,
        "WifiP2pInfo:" +
                "\n\tisGroupOwner: " + this.isGroupOwner +
                "\n\tgroupFormed: " + this.groupFormed +
                "\n\tgroupOwnerAddress: " + this.groupOwnerAddress?.hostAddress
    )
}

internal fun WifiDirectManager.wifiDirectInfo(): String {
    val tag = "wifiDirectInfo/${randomString(2u)}"

    var info = ""

    val wifiDB = this.wifi

    info += "P2P Info: " + if (null == wifiDB.p2pInfo) "null" else ""
    info += "\n\tState / Wifi Permissions: ${(if (isWifiP2pEnabled) "Enabled" else "Disabled")} / ${(if (checkWifiPermissions()) "Yes" else "No")}" +
            "\n\tis Formed/Owner: ${wifiDB.isGroupFormed}/${wifiDB.isGroupOwner}" +
            "\n\tGroup Address: " + wifiDB.p2pInfo?.groupOwnerAddress +
            "\n\tLocal IPAddress: " + localIp

    info += "\nGroup Info: " + groupOwner?.device?.uniqueWifiId()

    info += "\n\tCurrent Device: ${thisDevice?.uniqueWifiId()} ${node.uid()}" +
            "\n\tGroup Owner: $groupOwnerName" +
            "\n\tInterface: ${wifiDB.groupInterface} ${wifiDB.groupInterfaceIpAddress}" +
            "\n\tGroup IP Address: $groupIp $groupServerPort" +
            "\n\tis Formed/Owner: $isGroupFormed/$isGroupOwner "+
            "\n\tnetworkName: " + wifiDB.networkName +
            "\n\tClient List: " + wifiDB.clientList?.joinToString(" ") { "\t[${it.deviceName}]" }

    val currentState = wifiDB.state
    val peersDiscoveryState = (currentState is WifiState.Enabled && currentState.peersDiscovery)
    val serviceDiscoveryActive = (currentState is WifiState.Enabled && currentState.serviceDiscovery)
    val serviceAdvAdd = (currentState is WifiState.Enabled && currentState.advertiseLocalService)
    val connecting = wifiDB.isServicePeerPresent

    info += "\nTick / Reset Countdown: ${wifiDB.tick} / ${if (wifiDB.isReady) "Off" else channelCountdown}"
    wifiDB.onEngineCoolingDown { errT ->
        info += if (errT.coolingDown) "\nLast P2p Error: ${errT.err.errStr}" else ""
        info += if (errT.coolingDown) "\nP2p Engine cool down: ${errT.description}" else ""
    }

    info += "\nWIFI Peers List "
    info += "\n Discovery/Services/LocalService: $peersDiscoveryState/$serviceDiscoveryActive/$serviceAdvAdd"
    info += "\n connectingAllowed: " + if (connecting) "Yes" else "No"
    info += "\n connectTo: ${connectToDevice?.uniqueWifiId} ${connectToDevice?.p2pConnection} ${connectToDevice?.cip?.value}"

    directPeers.forEach { (_, device) ->
        val sInfo = directPeers[device.uniqueWifiId]?.serviceInfo
        val serviceInfo = if (null != sInfo) ("${sInfo.id} ${sInfo.unique} ${sInfo.rnd} ${sInfo.localServerPort}") else ("null")

        info += "\n " + device.name + " [${device.uniqueWifiId}]" +
                "\n\t" + "walkieTalkie service: $serviceInfo" + " ${device.hasService} " +
                "\n\t" + "isGroupOwner: " + device.isGroupOwner +
                //"\n\t" + "maAddress: " + device.address +
                "\n\t" + "connection status: ${device.p2pConnection} ${device.cip.value}"
    }

    info += "\nWIFI WalkieTalkie Peers List "
    directPeers.forEach { (key, device) ->
        info += "\n$key -> ${if (key != device.uniqueWifiId) "${device.uniqueWifiId} ???" else "" } ${device.hasService}"
    }

    /* logd(tag, info) */

    return info
}