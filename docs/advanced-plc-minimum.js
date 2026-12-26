// Zeit pro Schritt in Millisekunden. Kleinere Werte dimmen schneller.
const DIM_UP_MS = 50;
const DIM_DOWN_MS = 50;
const DIM_STEP = 0.05;

var cache = {};

function SetPowerCycleFor(channelName, timeout, maxPcnt, minPwr) {
    var state = cache[channelName];

    // Abschalt-Timer zurücksetzen
    clearTimeout(state._toOff);

    // Nur hochfahren, wenn nötig
    if (state.direction !== 1 && (state.currentPower < maxPcnt || state.direction == -1)) {
        clearInterval(state._to);
        state.direction = 1;

        state._to = setInterval(() => {
            state.currentPower = Math.min(
                state.currentPower + DIM_STEP, maxPcnt
            );

            setWirelessChannel(channelName, state.currentPower);

            if (state.currentPower >= maxPcnt) {
                clearInterval(state._to);
                state.direction = 0;
            }
        }, DIM_UP_MS);
    }

    // Nach Timeout langsam herunterfahren
    state._toOff = setTimeout(() => {
        clearInterval(state._to);
        state.direction = -1;

        state._to = setInterval(() => {
            state.currentPower = Math.max(
                state.currentPower - DIM_STEP, minPwr
            );

            setWirelessChannel(channelName, state.currentPower);

            if (state.currentPower <= minPwr) {
                clearInterval(state._to);
                state.direction = 0;
            }
        }, DIM_DOWN_MS);
    }, timeout);
}

function AttachPresenceToChannels(presenceChannel, channelName, timeout, maxPwr, minPwr) {
    if (!cache[channelName]) {
        cache[channelName] = {
            _to: null,
            _toOff: null,
            currentPower: minPwr,
            direction: 0
        };
        setWirelessChannel(channelName, minPwr);
    }

    var sensor = { lastTrigger: 0 };
    AttachEventHandler(wirelessChannel(presenceChannel), (value, previous) => {
        if (value >= 0.1 && (previous < 0.1 || ticks - sensor.lastTrigger >= 20)) {
            sensor.lastTrigger = ticks;
            SetPowerCycleFor(channelName, timeout, maxPwr, minPwr);
        }
    });
}

AttachPresenceToChannels("UGPresence", "UG", 10000, 1, 0.2);
AttachPresenceToChannels("PwrTnlPresence", "PwrTnl", 10000, 1, 0.2);

setWirelessChannel("Stairs", 1);
