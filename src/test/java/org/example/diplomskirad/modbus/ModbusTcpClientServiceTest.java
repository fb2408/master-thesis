package org.example.diplomskirad.modbus;

import com.ghgande.j2mod.modbus.ModbusException;
import com.ghgande.j2mod.modbus.io.ModbusTCPTransaction;
import com.ghgande.j2mod.modbus.msg.ReadMultipleRegistersRequest;
import com.ghgande.j2mod.modbus.msg.ReadMultipleRegistersResponse;
import com.ghgande.j2mod.modbus.msg.WriteMultipleRegistersRequest;
import com.ghgande.j2mod.modbus.net.TCPMasterConnection;
import com.ghgande.j2mod.modbus.procimg.SimpleRegister;
import lombok.extern.slf4j.Slf4j;
import org.example.diplomskirad.modbus.models.InverterModbusRegister;
import org.example.diplomskirad.modbus.models.ModbusInverterConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

@Slf4j
@ExtendWith(MockitoExtension.class)
class ModbusTcpClientServiceTest {

    @Mock private TCPMasterConnection connection;
    @Mock private ModbusTCPTransaction transaction;
    @Mock private ReadMultipleRegistersResponse readResponse;

    /** Subclass that replaces newTransaction() so we never need a real TCP socket. */
    private ModbusTcpClientService service;

    @BeforeEach
    void setUp() throws Exception {
        service = new ModbusTcpClientService() {
            @Override
            protected ModbusTCPTransaction newTransaction() {
                return transaction;
            }
        };
        injectConnection(connection);
        when(connection.isConnected()).thenReturn(true);
    }

    // ── Read one register ─────────────────────────────────────────────────────

    @Test
    void read_batterySoc_returnsScaledValue() throws Exception {
        // BatterySoc: address=37004, U_INT_16, scale=0.1 → 750 * 0.1 = 75.0
        givenReadReturns(750);

        Double result = service.read(register("BatterySoc"));

        log.info("[READ ] BatterySoc | addr=37004 | raw=750 | scaled={}", result);
        assertThat(result).isEqualTo(75.0);
        verifyReadRequest(37004, 1);
    }

    @Test
    void read_inverterAcPower_decodesInt32BigEndian() throws Exception {
        // InverterAcPower: addresses=[32080,32081], INT_32, scale=1.0
        // hi=0x0001, lo=0x86A0 → raw=100000 → 100000 * 1.0 = 100000.0 W
        givenReadReturns(0x0001, 0x86A0);

        Double result = service.read(register("InverterAcPower"));

        log.info("[READ ] InverterAcPower | addr=32080..32081 | raw=[0x0001, 0x86A0] | scaled={} W", result);
        assertThat(result).isEqualTo(100000.0);
        verifyReadRequest(32080, 2);
    }

    @Test
    void read_maximumInverterAcPower_decodesUInt32() throws Exception {
        // MaximumInverterAcPower: addresses=[30075,30076], U_INT_32, scale=1.0
        // hi=0x0000, lo=0x4E20 → raw=20000 → 20000 W
        givenReadReturns(0x0000, 0x4E20);

        Double result = service.read(register("MaximumInverterAcPower"));

        log.info("[READ ] MaximumInverterAcPower | addr=30075..30076 | raw=[0x0000, 0x4E20] | scaled={} W", result);
        assertThat(result).isEqualTo(20000.0);
        verifyReadRequest(30075, 2);
    }

    // ── Read all registers ────────────────────────────────────────────────────

    @Test
    void readAll_returnsEntryForEveryRegisterInHuaweiList() throws Exception {
        givenReadAlwaysReturns(100);

        Map<String, Double> result = service.readAll();

        log.info("[READ ALL] {} registers read:", result.size());
        result.forEach((key, value) -> log.info("  {}: {}", key, value));
        // spot-check a few keys
        assertThat(result).containsKeys(
                "BatterySoc",
                "InverterAcPower",
                "BatteryChargingPower",
                "BatteryMaxChargePower",
                "BatteryMaxDischargePower",
                "BatteryForcedChargeDischargeCmd"
        );
    }

    @Test
    void readAll_skipsFailingRegister_andReturnsRemainingOnes() throws Exception {
        int total = ModbusInverterConstants.HuaweiInverterModbusRegistersList.size();
        String failingRegister = ModbusInverterConstants.HuaweiInverterModbusRegistersList.get(0).getAddressName();
        // First execute() call throws; every subsequent call succeeds with 0
        doThrow(new ModbusException("timeout"))
                .doAnswer(inv -> {
                    when(readResponse.getRegister(anyInt())).thenReturn(new SimpleRegister(0));
                    when(transaction.getResponse()).thenReturn(readResponse);
                    return null;
                })
                .when(transaction).execute();

        Map<String, Double> result = service.readAll();

        log.info("[READ ALL] {} of {} registers read (skipped: {} — simulated timeout)", result.size(), total, failingRegister);
        result.forEach((key, value) -> log.info("  {}: {}", key, value));
        assertThat(result).hasSize(total - 1);
    }

    // ── Write one register ────────────────────────────────────────────────────

    @Test
    void write_batteryForcedChargeDischargeCmd_sendsRawValueAsIs() throws Exception {
        // scale=null → raw = value as-is (0xAA = 170)
        doNothing().when(transaction).execute();
        ArgumentCaptor<WriteMultipleRegistersRequest> captor = ArgumentCaptor.forClass(WriteMultipleRegistersRequest.class);

        service.write(register("BatteryForcedChargeDischargeCmd"), 0xAA);

        verify(transaction).setRequest(captor.capture());
        WriteMultipleRegistersRequest req = captor.getValue();
        log.info("[WRITE] BatteryForcedChargeDischargeCmd | addr={} | words=[0x{} ]",
                req.getReference(), Integer.toHexString(req.getRegisters()[0].getValue()).toUpperCase());
        assertThat(req.getReference()).isEqualTo(47100);
        assertThat(req.getRegisters()[0].getValue()).isEqualTo(0xAA);
    }

    @Test
    void write_batteryChargeDischargeTargetSoc_appliesInverseScale() throws Exception {
        // scale=0.1 → writing 80.0 % → raw = 80.0 / 0.1 = 800
        doNothing().when(transaction).execute();
        ArgumentCaptor<WriteMultipleRegistersRequest> captor = ArgumentCaptor.forClass(WriteMultipleRegistersRequest.class);

        service.write(register("BatteryChargeDischargeTargetSoc"), 80.0);

        verify(transaction).setRequest(captor.capture());
        WriteMultipleRegistersRequest req = captor.getValue();
        log.info("[WRITE] BatteryChargeDischargeTargetSoc | addr={} | physical=80.0% | raw={} (÷0.1)",
                req.getReference(), req.getRegisters()[0].getValue());
        assertThat(req.getReference()).isEqualTo(47101);
        assertThat(req.getRegisters()[0].getValue()).isEqualTo(800);
    }

    @Test
    void write_batteryMaxChargePowerControl_encodesUInt32BigEndian() throws Exception {
        // addresses=[47247,47248], U_INT_32, scale=null → raw=5000 → hi=0x0000, lo=0x1388
        doNothing().when(transaction).execute();
        ArgumentCaptor<WriteMultipleRegistersRequest> captor = ArgumentCaptor.forClass(WriteMultipleRegistersRequest.class);

        service.write(register("BatteryMaxChargePowerControl"), 5000);

        verify(transaction).setRequest(captor.capture());
        WriteMultipleRegistersRequest req = captor.getValue();
        log.info("[WRITE] BatteryMaxChargePowerControl | addr={}..{} | value=5000 W | words=[hi=0x{}, lo=0x{}]",
                req.getReference(), req.getReference() + 1,
                Integer.toHexString(req.getRegisters()[0].getValue()).toUpperCase(),
                Integer.toHexString(req.getRegisters()[1].getValue()).toUpperCase());
        assertThat(req.getReference()).isEqualTo(47247);
        assertThat(req.getRegisters()[0].getValue()).isEqualTo(0x0000); // high word
        assertThat(req.getRegisters()[1].getValue()).isEqualTo(0x1388); // low word
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private InverterModbusRegister register(final String addressName) {
        return ModbusInverterConstants.HuaweiInverterModbusRegistersList.stream()
                .filter(r -> r.getAddressName().equals(addressName))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Register not found: " + addressName));
    }

    private void givenReadReturns(final int... rawWords) throws ModbusException {
        SimpleRegister[] regs = new SimpleRegister[rawWords.length];
        for (int i = 0; i < rawWords.length; i++) regs[i] = new SimpleRegister(rawWords[i]);
        when(readResponse.getRegister(anyInt())).thenAnswer(inv -> regs[(int) inv.getArgument(0)]);
        when(transaction.getResponse()).thenReturn(readResponse);
        doNothing().when(transaction).execute();
    }

    private void givenReadAlwaysReturns(final int rawValue) throws ModbusException {
        when(readResponse.getRegister(anyInt())).thenReturn(new SimpleRegister(rawValue));
        when(transaction.getResponse()).thenReturn(readResponse);
        doNothing().when(transaction).execute();
    }

    private void verifyReadRequest(final int expectedAddress, final int expectedWordCount) {
        ArgumentCaptor<ReadMultipleRegistersRequest> captor = ArgumentCaptor.forClass(ReadMultipleRegistersRequest.class);
        verify(transaction).setRequest(captor.capture());
        assertThat(captor.getValue().getReference()).isEqualTo(expectedAddress);
        assertThat(captor.getValue().getWordCount()).isEqualTo(expectedWordCount);
    }

    private void injectConnection(final TCPMasterConnection conn) throws Exception {
        Field field = ModbusTcpClientService.class.getDeclaredField("connection");
        field.setAccessible(true);
        field.set(service, conn);
    }
}
