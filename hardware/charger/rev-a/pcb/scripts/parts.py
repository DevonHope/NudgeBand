"""NudgeBand inductive charger rev A: parts and netlist (single source for the schematic, later the board and BOM).
The RP2040 core, USB-C input, fuse, 3.3 V regulator, BOOTSEL and LEDs are copied from the dock rev C board
(hardware/dock/rev-c/pcb), which passed bring-up. New: the coil driver, its tank and the three sense inputs.
(ref, lib:symbol, value, footprint, LCSC, MPN, {pin: net}, [no-connect pins], description)
LCSC "" on a fitted part = number still to be chosen at the BOM pass (see ../README.md)."""
R0402 = "Resistor_SMD:R_0402_1005Metric"
C0402 = "Capacitor_SMD:C_0402_1005Metric"
C0603 = "Capacitor_SMD:C_0603_1608Metric"
C0805 = "Capacitor_SMD:C_0805_2012Metric"
SOT6 = "Package_TO_SOT_SMD:SOT-23-6"
def R(ref, val, lcsc, a, b, desc="", fp=R0402, mpn=""): return (ref, "Device:R", val, fp, lcsc, mpn, {"1": a, "2": b}, [], desc)
def C(ref, val, lcsc, a, b="GND", fp=C0402, desc="", mpn=""): return (ref, "Device:C", val, fp, lcsc, mpn, {"1": a, "2": b}, [], desc)
def TP(ref, val, net, desc="", fp="TestPoint:TestPoint_Pad_D1.0mm"): return (ref, "Connector:TestPoint", val, fp, "", "", {"1": net}, [], desc)

RP_GPIO_NC = [2, 3, 7, 8, 9, 11, 12, 13, 14, 15, 16, 17, 18, 29, 30, 31, 32, 34, 35, 36, 37, 41]
PARTS = [
    # ---------------- RP2040 core (as dock rev C) ----------------
    ("U1", "MCU_RaspberryPi:RP2040", "RP2040", "Package_DFN_QFN:QFN-56-1EP_7x7mm_P0.4mm_EP3.2x3.2mm", "C2040", "Raspberry Pi RP2040",
     {**{p: "+3V3" for p in ("1", "10", "22", "33", "42", "49", "43", "44", "48")},
      "4": "DRV_INA", "5": "DRV_INB", "6": "DRV_EN", "27": "LED_CHG", "28": "LED_FAULT",
      "38": "ISENSE", "39": "TANK_SENSE", "40": "PAD_TEMP",
      "19": "GND", "20": "XIN", "21": "XOUT", "23": "+1V1", "50": "+1V1", "45": "+1V1",
      "24": "RP_SWCLK", "25": "RP_SWDIO", "26": "RUN", "46": "USB_DM_MCU", "47": "USB_DP_MCU",
      "51": "QSPI_SD3", "52": "QSPI_SCLK", "53": "QSPI_SD0", "54": "QSPI_SD2", "55": "QSPI_SD1", "56": "QSPI_SS", "57": "GND"},
     [str(p) for p in RP_GPIO_NC], "GPIO2/3 = PIO side-set pair (bridge legs, dead time in PIO); ADC0-2 = current, tank, temperature"),
    ("U2", "Memory_Flash:W25Q16JVSS", "W25Q16JVSNIQ", "Package_SO:SOIC-8_3.9x4.9mm_P1.27mm", "C2456211", "Winbond W25Q16JVSNIQ",
     {"1": "QSPI_SS", "2": "QSPI_SD1", "3": "QSPI_SD2", "4": "GND", "5": "QSPI_SD0", "6": "QSPI_SCLK", "7": "QSPI_SD3", "8": "+3V3"}, [], "2 MB QSPI flash"),
    ("Y1", "Device:Crystal_GND24", "12MHz 12pF", "Crystal:Crystal_SMD_3225-4Pin_3.2x2.5mm", "C2981639", "3225-12-12-10-10/A",
     {"1": "XIN", "3": "XOUT_X", "2": "GND", "4": "GND"}, [], "RP2040 clock, 12 MHz"),
    C("C1", "15pF", "C1548", "XIN"), C("C2", "15pF", "C1548", "XOUT_X"),
    R("R1", "1k", "C11702", "XOUT", "XOUT_X", "crystal drive limit (as on the Pico)"),
    ("J1", "Connector:USB_C_Receptacle_USB2.0_16P", "USB-C", "charger:USB_C_Receptacle_HRO_TYPE-C-31-M-12", "C165948", "HRO TYPE-C-31-M-12",
     {"A4": "VBUS", "A9": "VBUS", "B4": "VBUS", "B9": "VBUS", "A1": "GND", "A12": "GND", "B1": "GND", "B12": "GND", "SH": "GND",
      "A5": "CC1", "B5": "CC2", "A6": "USB_DP", "B6": "USB_DP", "A7": "USB_DM", "B7": "USB_DM"}, ["A8", "B8"], "5 V in; USB data for UF2 firmware updates"),
    R("R2", "5.1k", "C25905", "CC1", "GND", "CC1 sink pull-down"), R("R3", "5.1k", "C25905", "CC2", "GND", "CC2 sink pull-down"),
    ("U3", "Power_Protection:USBLC6-2SC6", "USBLC6-2SC6", SOT6, "C7519", "ST USBLC6-2SC6",
     {"1": "USB_DP", "6": "USB_DP", "3": "USB_DM", "4": "USB_DM", "5": "VBUS", "2": "GND"}, [], "USB ESD"),
    R("R4", "27", "C25100", "USB_DP", "USB_DP_MCU"), R("R5", "27", "C25100", "USB_DM", "USB_DM_MCU"),
    ("F1", "Device:Polyfuse", "500mA", "Fuse:Fuse_0805_2012Metric", "C181350", "FSMD050-0805-R", {"1": "VBUS", "2": "VBUS_F"}, [], "USB input fuse (the pad draws < 0.25 A)"),
    C("C3", "10uF", "C19702", "VBUS_F", fp=C0603),
    ("U4", "Regulator_Linear:XC6206PxxxMR", "XC6206P332MR", "Package_TO_SOT_SMD:SOT-23-3", "C2897477", "Torex XC6206P332MR",
     {"3": "VBUS_F", "2": "+3V3", "1": "GND"}, [], "3.3 V for the RP2040, flash, current amplifier and sense dividers"),
    C("C4", "1uF", "C52923", "+3V3"),
    C("C8", "100nF", "C1525", "+3V3"), C("C9", "100nF", "C1525", "+3V3"), C("C10", "100nF", "C1525", "+3V3"),
    C("C11", "100nF", "C1525", "+3V3"), C("C12", "100nF", "C1525", "+3V3"), C("C13", "100nF", "C1525", "+3V3"),
    C("C14", "1uF", "C52923", "+3V3", desc="VREG_VIN"), C("C15", "1uF", "C52923", "+1V1", desc="VREG_VOUT, at pin 45"),
    C("C16", "100nF", "C1525", "+1V1"), C("C17", "100nF", "C1525", "+3V3", desc="flash"),
    C("C22", "100nF", "C1525", "+3V3", desc="ADC_AVDD (pin 43)"),
    C("C23", "100nF", "C160831", "+3V3", fp="Capacitor_SMD:C_0201_0603Metric", desc="USB_VDD / IOVDD (pins 48, 49)"),
    C("C24", "100nF", "C160831", "+1V1", fp="Capacitor_SMD:C_0201_0603Metric", desc="DVDD (pin 50)"),
    R("R7", "10k", "C25744", "+3V3", "RUN"), R("R8", "10k", "C25744", "+3V3", "QSPI_SS"),
    R("R9", "1k", "C11702", "QSPI_SS", "BOOT"),
    ("SW1", "Switch:SW_Push", "BOOTSEL", "Button_Switch_SMD:SW_SPST_TS-1088-xR020", "C720477", "XKB TS-1088-AR02016",
     {"1": "BOOT", "2": "GND"}, [], "hold while plugging in USB to get the UF2 drive"),
    ("D1", "Device:LED", "green CHG", "LED_SMD:LED_0603_1608Metric", "C72043", "green 0603", {"1": "LED_CHG_K", "2": "LED_CHG"}, [], "band charging (GPIO16)"),
    R("R13", "1k", "C11702", "LED_CHG_K", "GND"),
    ("D2", "Device:LED", "red FAULT", "LED_SMD:LED_0603_1608Metric", "C2286", "KENTO KT-0603R", {"1": "LED_FAULT_K", "2": "LED_FAULT"}, [], "no band / metal / too hot (GPIO17)"),
    R("R14", "1k", "C11702", "LED_FAULT_K", "GND"),
    TP("TP1", "RP_SWCLK", "RP_SWCLK", "RP2040 SWD (recovery)"), TP("TP2", "RP_SWDIO", "RP_SWDIO", "RP2040 SWD (recovery)"),
    TP("TP3", "RUN", "RUN", "RP2040 reset"), TP("TP4", "GND", "GND", "ground"),
    # ---------------- coil driver: UCC27524 as a full bridge ----------------
    # The two 5 A low-side driver outputs are totem poles, so OUTA and OUTB are the two legs of a full bridge.
    # PIO drives INA/INB in antiphase with a short dead time; phase shift between them sets the power.
    # INA/INB have internal pull-downs (both legs low = no current at reset); EN is pulled low so nothing runs until firmware says so.
    R("R20", "0.1", "C2442624", "VBUS_F", "VDRV", fp="Resistor_SMD:R_0603_1608Metric", desc="supply current shunt, 1 %, 0603 (10 V/A at ISENSE)"),
    ("U5", "Amplifier_Current:INA180A3", "INA180A3", "Package_TO_SOT_SMD:SOT-23-5", "C122882", "TI INA180A3IDBVR",
     {"1": "ISENSE_RAW", "2": "GND", "3": "VBUS_F", "4": "VDRV", "5": "+3V3"}, [], "high-side current, gain 100"),
    R("R21", "1k", "C11702", "ISENSE_RAW", "ISENSE"), C("C25", "10nF", "C15195", "ISENSE", desc="ADC filter (~16 kHz)"),
    C("C26", "100nF", "C1525", "+3V3", desc="INA180 supply"),
    ("U6", "Driver_FET:UCC27524D", "UCC27524", "Package_SO:SOIC-8_3.9x4.9mm_P1.27mm", "C465729", "TI UCC27524DR",
     {"1": "DRV_EN", "2": "DRV_INA", "3": "GND", "4": "DRV_INB", "5": "TX_OUTB", "6": "VDRV", "7": "TX_OUTA", "8": "DRV_EN"}, [],
     "dual 5 A driver used as a full bridge (TTL inputs, 3.3 V logic OK)"),
    C("C27", "10uF", "C19702", "VDRV", fp=C0603, desc="bridge bulk"), C("C28", "1uF", "C52923", "VDRV", desc="at U6 VDD"),
    C("C29", "100nF", "C1525", "VDRV", desc="at U6 VDD"),
    R("R22", "10k", "C25744", "DRV_EN", "GND", desc="holds the driver off until firmware enables it (EN has an internal pull-up)"),
    # series tank: C30 + C31 (+ C32 trim) with the 26 uH coil, ~400 kHz (tuned for the band's coil at k = 0.45)
    C("C30", "6.8nF C0G 100V", "C2242682", "TX_OUTA", "TX_A", fp=C0805, desc="series tank, C0G only (up to ~25 V peak with no band)"),
    C("C31", "820pF C0G 50V", "C107057", "TX_OUTA", "TX_A", fp=C0603, desc="series tank: 7.6 nF with 26 uH x (1 - 0.45^2) = 400 kHz"),
    C("C32", "DNP", "", "TX_OUTA", "TX_A", fp=C0603, desc="tank trim (C0G)"),
    TP("TP5", "COIL A", "TX_A", "transmitter coil lead", fp="TestPoint:TestPoint_Pad_2.0x2.0mm"),
    TP("TP6", "COIL B", "TX_OUTB", "transmitter coil lead", fp="TestPoint:TestPoint_Pad_2.0x2.0mm"),
    ("L1", "Device:L", "26uH Wurth 760308101214", "", "", "Wurth 760308101214",
     {"1": "TX_A", "2": "TX_OUTB"}, [], "transmitter coil, 19 mm x 0.8 mm, on a ferrite sheet (Wurth 354005) under the pad's 0.6 mm top skin; not on the board"),
    # tank voltage: peak detector at the coil, for band-present / coupling / metal checks
    ("D3", "Device:D", "1N4148WS", "Diode_SMD:D_SOD-323", "C2128", "1N4148WS", {"1": "TANK_PK", "2": "TX_A"}, [], "peak detector"),
    C("C33", "10nF", "C15195", "TANK_PK", desc="peak hold (50 V)"),
    R("R23", "100k", "C25741", "TANK_PK", "TANK_SENSE", desc="divider top: 36 V peak -> 3.3 V"),
    R("R24", "10k", "C25744", "TANK_SENSE", "GND", desc="divider bottom (also discharges C33, ~1 ms)"),
    # pad temperature, NTC on the board under the coil centre
    R("R25", "10k", "C25744", "+3V3", "PAD_TEMP", desc="NTC divider top"),
    ("TH1", "Device:Thermistor_NTC", "10k B3380", R0402, "C77131", "Murata NCP15XH103F03RC", {"1": "PAD_TEMP", "2": "GND"}, [], "pad temperature, under the coil"),
    C("C34", "100nF", "C1525", "PAD_TEMP", desc="ADC filter"),
]
FLAGS = ["VBUS", "VBUS_F", "GND", "VDRV"]
DNP = {"C32"}
OFFBOARD = {"L1"}
