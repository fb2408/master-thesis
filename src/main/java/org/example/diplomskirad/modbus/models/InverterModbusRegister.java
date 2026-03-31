package org.example.diplomskirad.modbus.models;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InverterModbusRegister {

    private String addressName;

    private List<Integer> registerAddresses;

    private ModbusRegisterDataTypes modbusRegisterDataTypes;

    private ModbusRegisterTbType modbusRegisterTbType;

    private Double scaleFactor;

    private WordOrder wordOrder;

    public int startAddress() {
        return registerAddresses.get(0);
    }

    public int registerCount() {
        return switch (modbusRegisterDataTypes) {
            case U_INT_16, INT_16 -> 1;
            case U_INT_32, INT_32, FLOAT_32 -> 2;
            case INT_64 -> 4;
        };
    }
}
