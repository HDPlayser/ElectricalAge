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
        sendShade(kanal, 0, 0);
    } else if (wetter >= 0.25 && dach) {
        sendShade(kanal, 100, 80);
    } else if (licht <= von) {
        sendShade(kanal, 0, 0);
    } else {
        var anteil = Math.max(0, Math.min(1, (licht - von) / (bis - von)));
        // Feste Winkelgrenzen je nach Kanalgruppe.
        if (dach) {
            sendShade(kanal, 100, 80 * anteil);
        } else {
            sendShade(kanal, 100, 20 * anteil);
        }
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

// Alte PLC-Versionen benoetigen feste Kanalnamen beim Senden.
function sendShade(kanal, pos, grad) {
    if (kanal == "CeilingShutter") {
        setShadePositionAndAngle("CeilingShutter", pos, grad);
    } else if (kanal == "PoolRoof") {
        setShadePositionAndAngle("PoolRoof", pos, grad);
    } else if (kanal == "PoolSide") {
        setShadePositionAndAngle("PoolSide", pos, grad);
    } else if (kanal == "M1") {
        setShadePositionAndAngle("M1", pos, grad);
    }
}
