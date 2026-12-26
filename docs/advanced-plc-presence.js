var cache = {};

function SetPowerCycleFor(channelName, timeout, maxPcnt) {
    if (!cache[channelName]) {
        cache[channelName] = {
            _to: null,
            _toOff: null,
            currentPower: 0,
            direction: 0
        };
    }

    var state = cache[channelName];

    // Abschalt-Timer zurücksetzen
    clearTimeout(state._toOff);
    log(ticks, channelName, "Timer bis Tick", ticks + timeout / 50, "Ziel", maxPcnt);

    // Nur hochfahren, wenn nötig
    if (state.currentPower < maxPcnt && state.direction !== 1) {
        clearInterval(state._to);
        state.direction = 1;
        log(ticks, channelName, "Hochdimmen ab", state.currentPower);

        state._to = setInterval(() => {
            state.currentPower = Math.min(
                state.currentPower + 0.05, maxPcnt
            );

            setWirelessChannel(channelName, state.currentPower);
            log(ticks, channelName, "hoch", state.currentPower);

            if (state.currentPower >= maxPcnt) {
                log(ticks, channelName, "Halte", state.currentPower);
                clearInterval(state._to);
                state.direction = 0;
            }
        }, 200);
    }

    // Nach Timeout langsam herunterfahren
    state._toOff = setTimeout(() => {
        clearInterval(state._to);
        state.direction = -1;
        log(ticks, channelName, "Timer abgelaufen, runter ab", state.currentPower);

        state._to = setInterval(() => {
            state.currentPower = Math.max(
                state.currentPower - 0.05, 0
            );

            setWirelessChannel(channelName, state.currentPower);
            log(ticks, channelName, "runter", state.currentPower);

            if (state.currentPower <= 0) {
                log(ticks, channelName, "Aus");
                clearInterval(state._to);
                state.direction = 0;
            }
        }, 200);
    }, timeout);
}

function AttachPresenceToChannels(presenceChannel, channelName, timeout, maxPwr) {
    var sensor = { lastTrigger: 0 };
    AttachEventHandler(wirelessChannel(presenceChannel), (value, previous) => {
        if (value >= 0.1 && (previous < 0.1 || ticks - sensor.lastTrigger >= 20)) {
            sensor.lastTrigger = ticks;
            log(ticks, presenceChannel, "Bewegung", value);
            SetPowerCycleFor(channelName, timeout, maxPwr);
        }
        if (value < 0.1 && previous >= 0.1) {
            log(ticks, presenceChannel, "Ruhe", value, "Timer laeuft weiter");
        }
    });
}

AttachPresenceToChannels("Praesenz", "Licht", 30000, 0.8);
