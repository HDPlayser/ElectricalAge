// Schwellen in Prozent (0 bis 100). Die zweite muss groesser sein.
AttachShadeToChannel("CeilingShutter", 40, 70);
AttachShadeToChannel("PoolRoof", 40, 70);
AttachShadeToChannel("PoolSide", 40, 85);
AttachShadeToChannel("M1", 40, 90);

function AttachShadeToChannel(shadeChannel, hochUnterPct, runterUeberPct) {
    AttachEventHandler(wirelessChannel("Daylight"), (value, previous) => {
        updateShade(shadeChannel, hochUnterPct, runterUeberPct);
    });
    AttachEventHandler(wirelessChannel("Weather"), (value, previous) => {
        updateShade(shadeChannel, hochUnterPct, runterUeberPct);
    });
}

function updateShade(kanal, von, bis) {
    var wetter = getWirelessChannel("Weather");
    var licht = getWirelessChannel("Daylight") * 100;
    var dach = kanal == "CeilingShutter" || kanal == "PoolRoof";

    if (wetter >= 0.75 || bis <= von) {
        setShadePositionAndAngle(kanal, 0, 0);
    } else if (wetter >= 0.25 && dach) {
        setShadePositionAndAngle(kanal, 100, 80);
    } else if (licht <= von) {
        setShadePositionAndAngle(kanal, 0, 0);
    } else {
        var anteil = Math.max(0, Math.min(1, (licht - von) / (bis - von)));
        var winkel = 20;
        if (dach) {
            winkel = 80;
        }
        setShadePositionAndAngle(kanal, 100, winkel * anteil);
    }
}

// Die Tuer bleibt nachts geschlossen.
function updateDoor() {
    if (getWirelessChannel("Weather") >= 0.75 || getWirelessChannel("Daylight") >= 0.25) {
        setShadePositionAndAngle("PoolSideDoor", 0, 0);
    } else {
        setShadePositionAndAngle("PoolSideDoor", 100, 0);
    }
}

AttachEventHandler(wirelessChannel("Daylight"), (value, previous) => {
    updateDoor();
});
AttachEventHandler(wirelessChannel("Weather"), (value, previous) => {
    updateDoor();
});
