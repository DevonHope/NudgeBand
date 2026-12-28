"""First-order model of the NudgeBand inductive link (band rev J receiver + charger rev A).

Series-tuned transmitter coil (charger) -> parallel-tuned receiver coil (band) -> bridge -> LDO -> BQ25125.
Fundamental-harmonic model; the bridge + reservoir cap is an AC resistance of R_L / 2.
Estimates only: coil Q at 400 kHz, the coupling k and the bridge losses must be measured on the bench.

    python3 link_model.py            # table over coupling k
"""
import cmath
import math

F0 = 400e3            # operating frequency (Hz)
L_TX, Q_TX = 26e-6, 30        # Wurth 760308101214 (Q 25 at 125 kHz; assumed 30 at 400 kHz)
L_RX, Q_RX = 11.8e-6, 15      # Wurth 760308101219 (Q 13 at 125 kHz; assumed 15 at 400 kHz)
K_DESIGN = 0.45       # tx cap compensates the leakage inductance at this coupling
R_BRIDGE = 0.4        # UCC27524 pull-up + pull-down + shunt + traces (ohm)
V_DIODES = 0.9        # two BAT54 drops at ~40 mA
I_LOAD = 0.035        # band input while charging: 30 mA charge + system
V_BAT = 3.8           # mid-charge cell voltage
V_LDO = 5.0
V_ORING = 0.4         # BAT54CW drop
VDC = 5.0             # bridge supply (USB)


def solve(k, drive, open_load=False):
    """drive = fraction of the full-bridge fundamental (phase-shift control); returns a dict of results."""
    w = 2 * math.pi * F0
    c_rx = 1 / (w ** 2 * L_RX)
    c_tx = 1 / (w ** 2 * L_TX * (1 - K_DESIGN ** 2))
    r_tx = w * L_TX / Q_TX + R_BRIDGE
    r_rx = w * L_RX / Q_RX
    m = k * math.sqrt(L_TX * L_RX)
    v1 = drive * 4 / math.pi * VDC / math.sqrt(2)          # rms fundamental
    vrect = 6.0
    for _ in range(400):
        r_ac = 1e7 if open_load else (vrect / I_LOAD) / 2
        z_tank = 1 / (1j * w * c_rx + 1 / r_ac)
        z_rx = 1j * w * L_RX + r_rx + z_tank
        i1 = v1 / (r_tx + 1j * w * L_TX + 1 / (1j * w * c_tx) + (w * m) ** 2 / z_rx)
        i2 = 1j * w * m * i1 / z_rx
        v2 = i2 * z_tank
        vrect = 0.8 * vrect + 0.2 * max(math.sqrt(2) * abs(v2) - V_DIODES, 0.05)
    p_in = (v1 * i1.conjugate()).real
    charging = not open_load and vrect > V_LDO - 0.6     # below this the BQ25125 input is too low to charge
    i_dc = I_LOAD if charging else 0
    return dict(vrect=vrect, i_tx=abs(i1), i_rx=abs(i2), p_in=p_in,
                p_tx_coil=abs(i1) ** 2 * r_tx, p_rx_coil=abs(i2) ** 2 * r_rx,
                p_diodes=V_DIODES * i_dc, p_ldo=max(vrect - V_LDO, 0) * i_dc,
                p_bq=(max(min(vrect, V_LDO) - V_ORING - V_BAT, 0) * 0.030) if charging else 0)


def drive_for(vrect_target, k=K_DESIGN):
    lo, hi = 0.05, 1.0
    for _ in range(40):
        mid = (lo + hi) / 2
        lo, hi = (mid, hi) if solve(k, mid)["vrect"] < vrect_target else (lo, mid)
    return (lo + hi) / 2


if __name__ == "__main__":
    d = drive_for(6.0)
    print(f"f0 {F0/1e3:.0f} kHz, drive {d:.2f} of full bridge (phase shift {2*math.degrees(math.asin(d)):.0f} deg), "
          f"Rx tank {1e9/((2*math.pi*F0)**2*L_RX):.1f} nF, Tx cap {1e9/((2*math.pi*F0)**2*L_TX*(1-K_DESIGN**2)):.2f} nF")
    print(" k     VRECT  open   I_tx   I_rx  P_in | band: coil  diodes  LDO   BQ   total | pad coil")
    for k in (0.0001, 0.35, 0.38, 0.42, 0.45, 0.48, 0.52, 0.6):
        a, o = solve(k, d), solve(k, d, open_load=True)
        band = a["p_rx_coil"] + a["p_diodes"] + a["p_ldo"] + a["p_bq"]
        print(f" {k:4.2f}  {a['vrect']:5.1f}  {o['vrect']:5.1f}  {a['i_tx']*1e3:4.0f}mA {a['i_rx']*1e3:4.0f}mA {a['p_in']*1e3:4.0f}mW |"
              f" {a['p_rx_coil']*1e3:4.0f}  {a['p_diodes']*1e3:4.0f}  {a['p_ldo']*1e3:4.0f}  {a['p_bq']*1e3:4.0f}  {band*1e3:4.0f}mW |"
              f" {a['p_tx_coil']*1e3:4.0f}mW")
