/*
 * Network Ping
 *
 * Pings an IP address on a schedule and exposes presence based on the result.
 * Uses hubitat.helper.NetworkUtils.ping, which runs on the hub itself, so the
 * target must be reachable from the hub's LAN.
 */

metadata {
    definition(name: "Network Ping", namespace: "UltronOfSpace", author: "UltronOfSpace") {
        capability "PresenceSensor"
        capability "Refresh"
        capability "Sensor"

        attribute "lastPing", "string"
        attribute "packetLoss", "number"
        attribute "avgResponseTime", "number"

        command "ping"
    }

    preferences {
        input name: "ipAddress", type: "string", title: "IP address", required: true
        input name: "pingCount", type: "number", title: "Packets per ping", defaultValue: 3, range: "1..10"
        input name: "pollingMinutes", type: "enum", title: "Polling interval",
            options: ["1", "5", "10", "15", "30", "60"], defaultValue: "5"
        input name: "retries", type: "number", title: "Retries before marking not present",
            defaultValue: 2, range: "0..5"
        input name: "logEnable", type: "bool", title: "Enable debug logging", defaultValue: false
    }
}

def installed() {
    state.failureStreak = 0
    updated()
}

def updated() {
    unschedule()
    if (!ipAddress) {
        log.warn "IP address not set; skipping schedule"
        return
    }
    switch (pollingMinutes ?: "5") {
        case "1":  runEvery1Minute("ping"); break
        case "5":  runEvery5Minutes("ping"); break
        case "10": runEvery10Minutes("ping"); break
        case "15": runEvery15Minutes("ping"); break
        case "30": runEvery30Minutes("ping"); break
        case "60": runEvery1Hour("ping"); break
    }
    ping()
}

def refresh() {
    ping()
}

def ping() {
    if (!ipAddress) {
        log.warn "IP address not configured"
        return
    }

    def count = (pingCount ?: 3) as int
    def result = hubitat.helper.NetworkUtils.ping(ipAddress, count)

    if (logEnable) log.debug "ping ${ipAddress} -> ${result}"

    def received = (result?.packetsReceived ?: "0") as int
    def transmitted = (result?.packetsTransmitted ?: count) as int
    def loss = transmitted > 0 ? ((transmitted - received) * 100 / transmitted) : 100
    def avg = (result?.rttAvg ?: "0") as BigDecimal

    sendEvent(name: "lastPing", value: new Date().format("yyyy-MM-dd HH:mm:ss"))
    sendEvent(name: "packetLoss", value: loss, unit: "%")
    sendEvent(name: "avgResponseTime", value: avg, unit: "ms")

    if (received > 0) {
        state.failureStreak = 0
        if (device.currentValue("presence") != "present") {
            sendEvent(name: "presence", value: "present",
                descriptionText: "${device.displayName} is present (${avg} ms)")
        }
    } else {
        state.failureStreak = (state.failureStreak ?: 0) + 1
        def threshold = (retries ?: 2) as int
        if (state.failureStreak > threshold && device.currentValue("presence") != "not present") {
            sendEvent(name: "presence", value: "not present",
                descriptionText: "${device.displayName} is not present after ${state.failureStreak} failed pings")
        }
    }
}
