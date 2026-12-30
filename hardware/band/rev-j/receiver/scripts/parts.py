"""NudgeBand band rev J receiver add-on: parts and netlist (single source for the schematic, the board and the BOM).

A 4.6 x 8.0 mm 2-layer board glued to the wrist cover floor at the antenna end, under the main board.
Coil (off-board, under the cell on a ferrite sheet) -> parallel C0G tank (~400 kHz) -> Schottky bridge -> VRECT
-> 5.0 V LDO -> Schottky -> VOUT. VOUT and GND go by two thin wires to the contact carrier's VIN and GND pins,
so the receiver feeds the main board through the same landings as the dock. The output Schottky stops the dock's
5 V from back-feeding the LDO; the LDO and the dock can't fight. Works on rev C main boards too (nothing on the main board changes).
(ref, lib:symbol, value, footprint, LCSC, MPN, {pin: net}, [no-connect pins], description)"""
PROJ = "nudgeband-receiver-rev-j"
TITLE = dict(title="NudgeBand band rev J - inductive charging receiver add-on (DRAFT)", date="2026-12-28", rev="J", paper="A4",
             comments=["4.6 x 8.0 mm, 2 layers, 0.6 mm; glued in the wrist cover at the antenna end",
                       "VOUT/GND wired to the contact carrier VIN/GND pins (same path as the dock)",
                       "Generated from scripts/parts.py"])
ROW_W = 280
C0402 = "Capacitor_SMD:C_0402_1005Metric"
C0603 = "Capacitor_SMD:C_0603_1608Metric"
PAD = "wakeband:Pad_SMD_0.8x1.2mm"


def C(ref, val, lcsc, a, b="GND", fp=C0402, desc="", mpn=""):
    return (ref, "Device:C", val, fp, lcsc, mpn, {"1": a, "2": b}, [], desc)


def TP(ref, val, net, desc):
    return (ref, "Connector:TestPoint", val, PAD, "", "", {"1": net}, [], desc)


PARTS = [
    TP("TP1", "COIL A", "RX_A", "coil lead (solder)"),
    TP("TP2", "COIL B", "RX_B", "coil lead (solder)"),
    TP("TP3", "VOUT", "VOUT", "wire to the contact carrier VIN pin"),
    TP("TP4", "GND", "GND", "wire to the contact carrier GND pin"),
    ("L1", "Device:L", "11.8uH Wurth 760308101219", "", "", "Wurth 760308101219",
     {"1": "RX_A", "2": "RX_B"}, [], "receiver coil, 15 x 0.6 mm, in the wrist cover under the cell on a 0.2 mm ferrite sheet "
     "(Wurth 354005, cut to 16 x 15.3 mm); hand-fitted, not on the board"),
    C("C1", "10nF C0G", "C3855387", "RX_A", "RX_B", mpn="Murata GRM1555C1E103JE01D", desc="parallel tank, C0G only (sets the resonance)"),
    C("C2", "3.3nF C0G", "C3875313", "RX_A", "RX_B", mpn="Gmc GMC04CG332J50NT",
      desc="parallel tank: 10 + 3.3 nF with 11.8 uH = 401 kHz; also the trim (swap for 2.7-3.9 nF C0G after measuring the coil in the case); any 0402 C0G 50 V 5% if out of stock"),
    ("D1", "wakeband:BAT54SDW", "BAT54SDW", "Package_TO_SOT_SMD:SOT-363_SC-70-6", "C77323", "JSCJ BAT54SDW",
     {"1": "GND", "4": "GND", "2": "VRECT", "5": "VRECT", "6": "RX_A", "3": "RX_B"}, [], "full-bridge rectifier: two series Schottky pairs in one SOT-363"),
    C("C4", "1uF 25V", "C52923", "VRECT", desc="rectifier reservoir and LDO input"),
    ("D2", "Device:D_Zener", "BZT52C15T", "Diode_SMD:D_SOD-523", "C2993015", "BZT52C15T",
     {"1": "VRECT", "2": "GND"}, [], "backstop clamp only (normal VRECT 5.5-8 V); keeps VRECT under the 25 V caps if the pad misbehaves"),
    ("U1", "wakeband:TPS70950DRV", "TPS70950", "Package_SON:WSON-6-1EP_2x2mm_P0.65mm_EP1x1.6mm", "C527527", "TI TPS70950DRVR",
     {"6": "VRECT", "4": "VRECT", "5": "VRECT", "3": "GND", "7": "GND", "1": "V5"}, ["2"],
     "5.0 V from VRECT (input to 30 V, 1 uA Iq); pin 5 is NC (no internal connection), tied to IN so one trace joins pins 4-6"),
    C("C5", "2.2uF", "C23630", "V5", fp=C0603, desc="LDO output (TPS709 needs >= 2.2 uF)"),
    ("D3", "Device:D_Schottky", "RB521S-30", "Diode_SMD:D_SOD-523", "C8523", "JSCJ RB521S-30",
     {"1": "VOUT", "2": "V5"}, [], "output diode: the dock's 5 V on VIN can't back-feed the LDO (about 0.4 V at 50 mA)"),
]
FLAGS = ["GND", "VRECT"]
DNP = set()
OFFBOARD = {"L1"}
