package org.example.diplomskirad.modbus;

import com.ghgande.j2mod.modbus.ModbusException;
import com.ghgande.j2mod.modbus.io.ModbusTCPTransaction;
import com.ghgande.j2mod.modbus.msg.ReadMultipleRegistersRequest;
import com.ghgande.j2mod.modbus.msg.ReadMultipleRegistersResponse;
import com.ghgande.j2mod.modbus.msg.WriteMultipleRegistersRequest;
import com.ghgande.j2mod.modbus.net.TCPMasterConnection;
import com.ghgande.j2mod.modbus.procimg.Register;
import com.ghgande.j2mod.modbus.procimg.SimpleRegister;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.diplomskirad.modbus.models.InverterModbusRegister;
import org.example.diplomskirad.modbus.models.ModbusRegisterDataTypes;
import org.example.diplomskirad.modbus.models.WordOrder;
import org.springframework.stereotype.Service;

import java.net.InetAddress;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class ModbusTcpClientService implements AutoCloseable {

    private static final int TIMEOUT_MS = 3000;

    private final String host = "0.0.0.0";
    private final int port = 1502;
    private final int unitId = 1;

    private TCPMasterConnection connection;

    // ── Connection ────────────────────────────────────────────────────────────

    public void connect() throws Exception {
        final InetAddress address = InetAddress.getByName(host);
        connection = new TCPMasterConnection(address);
        connection.setPort(port);
        connection.setTimeout(TIMEOUT_MS);
        connection.connect();
        log.info("Modbus TCP connected to {}:{} unit={}", host, port, unitId);
    }

    @Override
    public void close() {
        if (connection != null && connection.isConnected()) {
            connection.close();
            log.info("Modbus TCP disconnected from {}:{}", host, port);
        }
    }

    // ── Read ──────────────────────────────────────────────────────────────────

    /**
     * Reads a single register and returns the scaled value.
     * Scale factor is applied as: rawValue * scaleFactor.
     * If scaleFactor is null, returns the raw integer value as Double.
     */
    public Double read(final InverterModbusRegister register) throws ModbusException {
        ensureConnected();
        final Register[] raw = readRaw(register.startAddress(), register.registerCount());
        final long rawValue = decode(raw, register.getModbusRegisterDataTypes(), register.getWordOrder());
        return applyScale(rawValue, register.getScaleFactor());
    }

    /**
     * Reads all registers from {@link org.example.diplomskirad.modbus.models.ModbusInverterConstants#HuaweiInverterModbusRegistersList}
     * and returns a map of addressName → scaled value.
     */
    public Map<String, Double> readAll() {
        final Map<String, Double> result = new HashMap<>();
        for (final InverterModbusRegister reg : org.example.diplomskirad.modbus.models.ModbusInverterConstants.HuaweiInverterModbusRegistersList) {
            try {
                final Double value = read(reg);
                result.put(reg.getAddressName(), value);
                log.debug("Read {}={}", reg.getAddressName(), value);
            } catch (ModbusException e) {
                log.warn("Failed to read register {} (addr={}): {}", reg.getAddressName(), reg.startAddress(), e.getMessage());
            }
        }
        return result;
    }

    // ── Write ─────────────────────────────────────────────────────────────────

    /**
     * Writes a value to the given register.
     * If the register has a scale factor, the value is divided by it before writing
     * (pass the physical value, not the raw integer).
     */
    public void write(final InverterModbusRegister register, final double value) throws ModbusException {
        ensureConnected();
        final long rawValue = toRaw(value, register.getScaleFactor());
        final Register[] words = encode(rawValue, register.getModbusRegisterDataTypes(), register.getWordOrder());

        final WriteMultipleRegistersRequest req = new WriteMultipleRegistersRequest(register.startAddress(), words);
        req.setUnitID(unitId);

        final ModbusTCPTransaction tx = newTransaction();
        tx.setRequest(req);
        tx.execute();

        log.debug("Wrote {}={} (raw={}) to addr={}", register.getAddressName(), value, rawValue, register.startAddress());
    }

    // ── Internal helpers ──────────────────────────────────────────────────────

    protected ModbusTCPTransaction newTransaction() {
        return new ModbusTCPTransaction(connection);
    }

    private Register[] readRaw(final int address, final int count) throws ModbusException {
        final ReadMultipleRegistersRequest req = new ReadMultipleRegistersRequest(address, count);
        req.setUnitID(unitId);

        final ModbusTCPTransaction tx = newTransaction();
        tx.setRequest(req);
        tx.execute();

        final ReadMultipleRegistersResponse response = (ReadMultipleRegistersResponse) tx.getResponse();
        final Register[] registers = new Register[count];
        for (int i = 0; i < count; i++) {
            registers[i] = response.getRegister(i);
        }
        return registers;
    }

    private long decode(final Register[] regs, final ModbusRegisterDataTypes type, final WordOrder wordOrder) {
        return switch (type) {
            case U_INT_16 -> regs[0].getValue() & 0xFFFFL;
            case INT_16 -> (long) regs[0].toShort();
            case U_INT_32 -> {
                final int hi = wordOrder == WordOrder.BIG_ENDIAN ? 0 : 1;
                final int lo = wordOrder == WordOrder.BIG_ENDIAN ? 1 : 0;
                yield ((regs[hi].getValue() & 0xFFFFL) << 16) | (regs[lo].getValue() & 0xFFFFL);
            }
            case INT_32, FLOAT_32 -> {
                final int hi = wordOrder == WordOrder.BIG_ENDIAN ? 0 : 1;
                final int lo = wordOrder == WordOrder.BIG_ENDIAN ? 1 : 0;
                final long raw = ((regs[hi].getValue() & 0xFFFFL) << 16) | (regs[lo].getValue() & 0xFFFFL);
                yield (int) raw; // sign-extend to 32-bit signed; caller casts FLOAT_32 via Float.intBitsToFloat if needed
            }
            case INT_64 -> {
                final int w0 = wordOrder == WordOrder.BIG_ENDIAN ? 0 : 3;
                final int w1 = wordOrder == WordOrder.BIG_ENDIAN ? 1 : 2;
                final int w2 = wordOrder == WordOrder.BIG_ENDIAN ? 2 : 1;
                final int w3 = wordOrder == WordOrder.BIG_ENDIAN ? 3 : 0;
                yield ((regs[w0].getValue() & 0xFFFFL) << 48)
                        | ((regs[w1].getValue() & 0xFFFFL) << 32)
                        | ((regs[w2].getValue() & 0xFFFFL) << 16)
                        | (regs[w3].getValue() & 0xFFFFL);
            }
        };
    }

    private Register[] encode(final long rawValue, final ModbusRegisterDataTypes type, final WordOrder wordOrder) {
        return switch (type) {
            case U_INT_16, INT_16 -> new Register[]{new SimpleRegister((int) (rawValue & 0xFFFF))};
            case U_INT_32, INT_32, FLOAT_32 -> {
                final int hiWord = (int) ((rawValue >> 16) & 0xFFFF);
                final int loWord = (int) (rawValue & 0xFFFF);
                if (wordOrder == WordOrder.BIG_ENDIAN) {
                    yield new Register[]{new SimpleRegister(hiWord), new SimpleRegister(loWord)};
                } else {
                    yield new Register[]{new SimpleRegister(loWord), new SimpleRegister(hiWord)};
                }
            }
            case INT_64 -> {
                final int w0 = (int) ((rawValue >> 48) & 0xFFFF);
                final int w1 = (int) ((rawValue >> 32) & 0xFFFF);
                final int w2 = (int) ((rawValue >> 16) & 0xFFFF);
                final int w3 = (int) (rawValue & 0xFFFF);
                if (wordOrder == WordOrder.BIG_ENDIAN) {
                    yield new Register[]{new SimpleRegister(w0), new SimpleRegister(w1), new SimpleRegister(w2), new SimpleRegister(w3)};
                } else {
                    yield new Register[]{new SimpleRegister(w3), new SimpleRegister(w2), new SimpleRegister(w1), new SimpleRegister(w0)};
                }
            }
        };
    }

    private Double applyScale(final long rawValue, final Double scaleFactor) {
        if (scaleFactor == null) return (double) rawValue;
        return rawValue * scaleFactor;
    }

    private long toRaw(final double value, final Double scaleFactor) {
        if (scaleFactor == null || scaleFactor == 0.0) return Math.round(value);
        return Math.round(value / scaleFactor);
    }

    private void ensureConnected() {
        if (connection == null || !connection.isConnected()) {
            throw new IllegalStateException("Modbus client is not connected. Call connect() first.");
        }
    }
}
