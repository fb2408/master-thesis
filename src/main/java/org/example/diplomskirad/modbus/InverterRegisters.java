package org.example.diplomskirad.modbus;

import org.example.diplomskirad.modbus.models.InverterModbusRegister;
import org.example.diplomskirad.modbus.models.ModbusRegisterDataTypes;
import org.example.diplomskirad.modbus.models.ModbusRegisterTbType;
import org.example.diplomskirad.modbus.models.MeasurementKeys;
import org.example.diplomskirad.modbus.models.WordOrder;

import java.util.List;

public final class InverterRegisters {

    private InverterRegisters() {}

    public static final List<InverterModbusRegister> ALL = List.of(

        // ── Inverter AC ──────────────────────────────────────────────────────
        new InverterModbusRegister(MeasurementKeys.MAXIMUM_INVERTER_AC_POWER,
                List.of(30075, 30076), ModbusRegisterDataTypes.U_INT_32, ModbusRegisterTbType.ATTRIBUTE, 1.0, WordOrder.BIG_ENDIAN),
        new InverterModbusRegister(MeasurementKeys.INVERTER_AC_POWER_CONTROL,
                List.of(40120), ModbusRegisterDataTypes.U_INT_16, ModbusRegisterTbType.ATTRIBUTE, 100.0, WordOrder.BIG_ENDIAN),
        new InverterModbusRegister(MeasurementKeys.INVERTER_AC_POWER,
                List.of(32080, 32081), ModbusRegisterDataTypes.INT_32, ModbusRegisterTbType.TELEMETRY, 1.0, WordOrder.BIG_ENDIAN),
        new InverterModbusRegister(MeasurementKeys.INVERTER_AC_POWER_CONTROL_PERCENTAGE,
                List.of(40125), ModbusRegisterDataTypes.INT_16, ModbusRegisterTbType.ATTRIBUTE, 1.0, WordOrder.BIG_ENDIAN),

        // ── Battery telemetry ─────────────────────────────────────────────────
        new InverterModbusRegister(MeasurementKeys.BATTERY_SOC,
                List.of(37004), ModbusRegisterDataTypes.U_INT_16, ModbusRegisterTbType.TELEMETRY, 0.1, WordOrder.BIG_ENDIAN),
        new InverterModbusRegister(MeasurementKeys.BATTERY_CHARGING_POWER,
                List.of(37001, 37002), ModbusRegisterDataTypes.INT_32, ModbusRegisterTbType.TELEMETRY, null, WordOrder.BIG_ENDIAN),
        new InverterModbusRegister(MeasurementKeys.BATTERY_MAX_CHARGE_POWER,
                List.of(37007, 37008), ModbusRegisterDataTypes.U_INT_32, ModbusRegisterTbType.TELEMETRY, null, WordOrder.BIG_ENDIAN),
        new InverterModbusRegister(MeasurementKeys.BATTERY_MAX_DISCHARGE_POWER,
                List.of(37009, 37010), ModbusRegisterDataTypes.U_INT_32, ModbusRegisterTbType.TELEMETRY, null, WordOrder.BIG_ENDIAN),

        // ── Battery control (write) ───────────────────────────────────────────
        new InverterModbusRegister(MeasurementKeys.BATTERY_WORKING_MODE,
                List.of(47086), ModbusRegisterDataTypes.U_INT_16, ModbusRegisterTbType.ATTRIBUTE, null, WordOrder.BIG_ENDIAN),
        new InverterModbusRegister(MeasurementKeys.BATTERY_CHARGE_DISCHARGE_CONTROL_MODE,
                List.of(47246), ModbusRegisterDataTypes.U_INT_16, ModbusRegisterTbType.ATTRIBUTE, null, WordOrder.BIG_ENDIAN),
        new InverterModbusRegister(MeasurementKeys.BATTERY_MAX_CHARGE_POWER_CONTROL,
                List.of(47247, 47248), ModbusRegisterDataTypes.U_INT_32, ModbusRegisterTbType.ATTRIBUTE, null, WordOrder.BIG_ENDIAN),
        new InverterModbusRegister(MeasurementKeys.BATTERY_MAX_DISCHARGE_POWER_CONTROL,
                List.of(47249, 47250), ModbusRegisterDataTypes.U_INT_32, ModbusRegisterTbType.ATTRIBUTE, null, WordOrder.BIG_ENDIAN),
        new InverterModbusRegister(MeasurementKeys.BATTERY_CHARGE_DISCHARGE_DURATION,
                List.of(47083), ModbusRegisterDataTypes.U_INT_16, ModbusRegisterTbType.ATTRIBUTE, null, WordOrder.BIG_ENDIAN),
        new InverterModbusRegister(MeasurementKeys.BATTERY_CHARGE_DISCHARGE_TARGET_SOC,
                List.of(47101), ModbusRegisterDataTypes.U_INT_16, ModbusRegisterTbType.ATTRIBUTE, 0.1, WordOrder.BIG_ENDIAN),
        new InverterModbusRegister(MeasurementKeys.BATTERY_FORCED_CHARGE_DISCHARGE_CMD,
                List.of(47100), ModbusRegisterDataTypes.U_INT_16, ModbusRegisterTbType.ATTRIBUTE, null, WordOrder.BIG_ENDIAN)
    );
}
