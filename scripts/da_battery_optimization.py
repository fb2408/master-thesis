import json
import sys

import numpy as np
import pandas as pd
import pyomo.environ as pyo

# Croatian network tariff parameters (HEP ODS, 2026)
NETWORK_PARAMS = {
    'Poduzetništvo NN Crveni': {'metering_point_fee': 7.06, 'ht_network': 0.037236, 'lt_network': 0.016945},
    'Poduzetništvo NN Bijeli': {'metering_point_fee': 7.06, 'ht_network': 0.065702, 'lt_network': 0.028689},
    'Poduzetništvo NN Plavi':  {'metering_point_fee': 7.06, 'ht_network': 0.052324, 'lt_network': 0.052324},
    'Poduzetništvo SN Bijeli': {'metering_point_fee': 11.283, 'ht_network': 0.023636, 'lt_network': 0.011816},
}

RES_FEE    = 0.013239
EXCISE_FEE = 0.0005
BATTERY_EFF = 0.92
INTERVAL_SECONDS = 900  # 15 minutes


def _check_no_gaps(timestamps, name):
    ts = sorted(timestamps)
    diffs = set(ts[i+1] - ts[i] for i in range(len(ts) - 1))
    if diffs - {INTERVAL_SECONDS}:
        bad = sorted(diffs - {INTERVAL_SECONDS})
        return f"{name} has irregular intervals (expected 900 s, found step(s): {bad})"
    return None


def _validate_coverage(solar_ts, consump_ts, prices_ts):
    errors = []

    solar_set  = set(solar_ts)
    prices_set = set(prices_ts)

    # Check for internal gaps in each series
    for ts_list, name in [
        (solar_ts,  'solar_forecast'),
        (prices_ts, 'cropex_prices'),
    ] + ([(consump_ts, 'consumption_forecast')] if consump_ts is not None else []):
        gap_err = _check_no_gaps(ts_list, name)
        if gap_err:
            errors.append(gap_err)

    # Check all series span the same window
    reference_set = solar_set

    prices_extra   = prices_set - reference_set
    prices_missing = reference_set - prices_set
    if prices_extra or prices_missing:
        if prices_missing:
            errors.append(
                f"cropex_prices is missing {len(prices_missing)} interval(s) present in solar_forecast. "
                f"First missing ts_start: {sorted(prices_missing)[:5]}"
            )
        if prices_extra:
            errors.append(
                f"cropex_prices has {len(prices_extra)} extra interval(s) not in solar_forecast. "
                f"First extra ts_start: {sorted(prices_extra)[:5]}"
            )

    if consump_ts is not None:
        consump_set = set(consump_ts)
        consump_extra   = consump_set - reference_set
        consump_missing = reference_set - consump_set
        if consump_missing:
            errors.append(
                f"consumption_forecast is missing {len(consump_missing)} interval(s) present in solar_forecast. "
                f"First missing ts: {sorted(consump_missing)[:5]}"
            )
        if consump_extra:
            errors.append(
                f"consumption_forecast has {len(consump_extra)} extra interval(s) not in solar_forecast. "
                f"First extra ts: {sorted(consump_extra)[:5]}"
            )

    return errors


def _parse_timeseries(entries):
    entries_sorted = sorted(entries, key=lambda e: e['ts'])
    timestamps = [e['ts'] for e in entries_sorted]
    first_key = next(iter(entries_sorted[0]['values']))
    values = np.array([e['values'][first_key] for e in entries_sorted])
    return timestamps, values


def _generate_ht_mask(timestamps_unix):
    dt_series = pd.to_datetime(timestamps_unix, unit='s', utc=True).tz_convert('Europe/Zagreb')
    dt_series = dt_series.tz_localize(None)

    start_dst = pd.Timestamp("2026-03-29 02:00:00")
    end_dst   = pd.Timestamp("2026-10-25 03:00:00")
    w_mask = (dt_series < start_dst) | (dt_series >= end_dst)

    is_ht = np.where(
        w_mask,
        (dt_series.hour >= 7) & (dt_series.hour < 21),
        (dt_series.hour >= 8) & (dt_series.hour < 22),
    )
    return is_ht.astype(int)


def _solve_battery_optimization(cons_vals, prod_vals, m_prices, ht_mask,
                                b_pow, b_cap, initial_soc,
                                conn_import_kw, conn_export_kw, cur_net,
                                timestamps_param=None):
    model = pyo.ConcreteModel()
    N = len(cons_vals)
    model.T_ALL    = pyo.RangeSet(0, N)
    model.T_ACTION = pyo.RangeSet(1, N)

    model.p_import = pyo.Var(model.T_ACTION, bounds=(0, conn_import_kw * 0.25))
    model.p_export = pyo.Var(model.T_ACTION, bounds=(0, conn_export_kw * 0.25))
    model.p_ch     = pyo.Var(model.T_ACTION, bounds=(0, b_pow * 0.25))
    model.p_dis    = pyo.Var(model.T_ACTION, bounds=(0, b_pow * 0.25))
    model.soc      = pyo.Var(model.T_ALL, bounds=(0, b_cap))

    c  = dict(enumerate(cons_vals, 1))
    p  = dict(enumerate(prod_vals, 1))
    mp = dict(enumerate(m_prices, 1))
    ht = dict(enumerate(ht_mask, 1))

    model.soc[0].fix(initial_soc)
    model.soc_cons = pyo.Constraint(
        model.T_ACTION,
        rule=lambda m, t: m.soc[t] == m.soc[t-1] + (m.p_ch[t] * BATTERY_EFF - m.p_dis[t] / BATTERY_EFF)
    )
    model.balance = pyo.Constraint(
        model.T_ACTION,
        rule=lambda m, t: m.p_ch[t] == p[t] + m.p_dis[t] + m.p_import[t] - m.p_export[t]
    )

    model.obj = pyo.Objective(
        expr=sum(
            model.p_import[t] * (
                (mp[t] / 1000) * 1.08 + 0.003 + RES_FEE + EXCISE_FEE +
                (cur_net['ht_network'] if ht[t] else cur_net['lt_network'])
            ) -
            model.p_export[t] * ((mp[t] / 1000) * 0.92 - 0.003)
            for t in model.T_ACTION
        ),
        sense=pyo.minimize
    )

    solver = pyo.SolverFactory("highs")
    solver.solve(model, tee=False)

    if timestamps_param is None:
        timestamps_param = list(range(1, N + 1))

    schedule = [
        {
            'ts': ts_val,
            'values': {
                'p_import_kwh':    round(pyo.value(model.p_import[t]), 6),
                'p_export_kwh':    round(pyo.value(model.p_export[t]), 6),
                'p_charge_kwh':    round(pyo.value(model.p_ch[t]), 6),
                'p_discharge_kwh': round(pyo.value(model.p_dis[t]), 6),
                'soc_kwh':         round(pyo.value(model.soc[t]), 6),
            }
        }
        for t, ts_val in enumerate(timestamps_param, 1)
    ]
    return schedule

def da_battery_main(**kwargs):
    try:
        data = json.loads(sys.stdin.read())

        # --- Battery & grid parameters ---
        tariff_model = data['tariff_model']
        cur_net      = NETWORK_PARAMS[tariff_model]

        b_pow       = data['battery']['power_kw']
        b_cap       = data['battery']['capacity_kwh']
        initial_soc = data['battery']['initial_soc_kwh']
        conn_import = data['grid_connection']['import_kw']
        conn_export = data['grid_connection']['export_kw']

        # --- Time series ---
        solar_ts, solar_w = _parse_timeseries(data['solar_forecast'])

        pure_pv = 'consumption_forecast' not in data
        if pure_pv:
            consump_ts = None
            consump_w  = np.zeros(len(solar_ts))
        else:
            consump_ts, consump_w = _parse_timeseries(data['consumption_forecast'])

        prices_ts = sorted([e['ts_start'] for e in data['cropex_prices']])
        prices    = np.array([e['price_eur_mwh'] for e in sorted(data['cropex_prices'], key=lambda e: e['ts_start'])])

        # --- Coverage validation ---
        errors = _validate_coverage(solar_ts, consump_ts, prices_ts)
        if errors:
            print("Input data does not cover the full optimization period:", file=sys.stderr)
            for err in errors:
                print(f"  - {err}", file=sys.stderr)
            sys.exit(255)

        # --- Convert W -> kWh per 15-min interval ---
        solar_kwh   = solar_w   / 4000.0
        consump_kwh = consump_w / 4000.0

        ht_mask = _generate_ht_mask(solar_ts)

        schedule = _solve_battery_optimization(
            cons_vals=consump_kwh,
            prod_vals=solar_kwh,
            m_prices=prices,
            ht_mask=ht_mask,
            b_pow=b_pow,
            b_cap=b_cap,
            initial_soc=initial_soc,
            conn_import_kw=conn_import,
            conn_export_kw=conn_export,
            cur_net=cur_net,
            timestamps_param=solar_ts,
        )

        output = {
            'schedule': schedule,
        }
        print(json.dumps(output))

    except Exception as e:
        print('Error in DA battery optimization script...', file=sys.stderr)
        print(e, file=sys.stderr)
        sys.exit(255)


if __name__ == "__main__":
    da_battery_main()
