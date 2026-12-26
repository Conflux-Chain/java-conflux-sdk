package conflux.web3j.types;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

public class AddressTests {
    @Test
    @DisplayName("Conflux Address Encode")
    void cfxAddressEncoderTest() throws Exception {
        assertEquals("cfx:aajg4wt2mbmbb44sp6szd783ry0jtad5bea80xdy7p", Address.encode("106d49f8505410eb4e671d51f7d96d2c87807b09", 1029), "");
        assertEquals("CFX:TYPE.USER:AAJG4WT2MBMBB44SP6SZD783RY0JTAD5BEA80XDY7P", Address.encode("106d49f8505410eb4e671d51f7d96d2c87807b09", 1029, true), "");
        assertEquals("cfx:acag4wt2mbmbb44sp6szd783ry0jtad5bex25t8vc9", Address.encode("806d49f8505410eb4e671d51f7d96d2c87807b09", 1029), "");
        assertEquals("CFX:TYPE.CONTRACT:ACAG4WT2MBMBB44SP6SZD783RY0JTAD5BEX25T8VC9", Address.encode("806d49f8505410eb4e671d51f7d96d2c87807b09", 1029, true), "");
        assertEquals("cfx:aaag4wt2mbmbb44sp6szd783ry0jtad5beaar3k429", Address.encode("006d49f8505410eb4e671d51f7d96d2c87807b09", 1029), "");
        assertEquals("CFX:TYPE.BUILTIN:AAAG4WT2MBMBB44SP6SZD783RY0JTAD5BEAAR3K429", Address.encode("006d49f8505410eb4e671d51f7d96d2c87807b09", 1029, true), "");

        assertEquals("cfx:aajg4wt2mbmbb44sp6szd783ry0jtad5bea80xdy7p", Address.encode("106d49f8505410eb4e671d51f7d96d2c87807b09", 1029, false), "");
        assertEquals("cfxtest:acag4wt2mbmbb44sp6szd783ry0jtad5be3xj925gz", Address.encode("806d49f8505410eb4e671d51f7d96d2c87807b09", 1, false), "");
        assertEquals("net10086:aaag4wt2mbmbb44sp6szd783ry0jtad5benr1ap5gp", Address.encode("006d49f8505410eb4e671d51f7d96d2c87807b09", 10086, false), "");

        assertEquals("cfx:acc7uawf5ubtnmezvhu9dhc6sghea0403y2dgpyfjp", Address.encode("0x85d80245dc02f5a89589e1f19c5c718e405b56cd", 1029, false), "");
        assertEquals("cfxtest:acc7uawf5ubtnmezvhu9dhc6sghea0403ywjz6wtpg", Address.encode("0x85d80245dc02f5a89589e1f19c5c718e405b56cd", 1, false), "");
        assertEquals("CFXTEST:TYPE.CONTRACT:ACC7UAWF5UBTNMEZVHU9DHC6SGHEA0403YWJZ6WTPG", Address.encode("0x85d80245dc02f5a89589e1f19c5c718e405b56cd", 1, true), "");

        assertEquals("cfx:aarc9abycue0hhzgyrr53m6cxedgccrmmyybjgh4xg", Address.encode("0x1a2f80341409639ea6a35bbcab8299066109aa55", 1029, false), "");
        assertEquals("cfxtest:aarc9abycue0hhzgyrr53m6cxedgccrmmy8m50bu1p", Address.encode("0x1a2f80341409639ea6a35bbcab8299066109aa55", 1, false), "");
        assertEquals("CFXTEST:TYPE.USER:AARC9ABYCUE0HHZGYRR53M6CXEDGCCRMMY8M50BU1P", Address.encode("0x1a2f80341409639ea6a35bbcab8299066109aa55", 1, true), "");

        assertEquals("cfx:aaejuaaaaaaaaaaaaaaaaaaaaaaaaaaaajrwuc9jnb", Address.encode("0x0888000000000000000000000000000000000002", 1029, false), "");
        assertEquals("cfxtest:aaejuaaaaaaaaaaaaaaaaaaaaaaaaaaaajh3dw3ctn", Address.encode("0x0888000000000000000000000000000000000002", 1, false), "");
        assertEquals("CFXTEST:TYPE.BUILTIN:AAEJUAAAAAAAAAAAAAAAAAAAAAAAAAAAAJH3DW3CTN", Address.encode("0x0888000000000000000000000000000000000002", 1, true), "");
        assertEquals("0x0888000000000000000000000000000000000002", Address.decode("CFXTEST:TYPE.BUILTIN:AAEJUAAAAAAAAAAAAAAAAAAAAAAAAAAAAJH3DW3CTN"), "");
        assertEquals("0x0888000000000000000000000000000000000002", Address.decode("cfxtest:aaejuaaaaaaaaaaaaaaaaaaaaaaaaaaaajh3dw3ctn"), "");
        assertEquals("0x0888000000000000000000000000000000000002", Address.decode("cfxtest:aaejuaaaaaaaaaaaaaaaaaaaaaaaaaaaajh3dw3ctn"), "");

        assertEquals("0x1a2f80341409639ea6a35bbcab8299066109aa55", Address.decode("cfx:aarc9abycue0hhzgyrr53m6cxedgccrmmyybjgh4xg"), "");
        assertEquals("0x85d80245dc02f5a89589e1f19c5c718e405b56cd", Address.decode("cfxtest:acc7uawf5ubtnmezvhu9dhc6sghea0403ywjz6wtpg"), "");
//
//        assertEquals("", CfxAddress.encode("", 10086, false), "");
//        assertEquals("", CfxAddress.encode("", 10086, false), "");
//        assertEquals("", CfxAddress.encode("", 10086, false), "");
    }

    @Test
    @DisplayName("Address Corner Case")
    void cfxAddressEncoderFailTest() throws Exception {
        // encode: null, invalid hex char, invalid hex length, invalid chainId
        Assertions.assertThrows(Exception.class, () -> {
            Address.encode("zzzz", 1);
        });
        Assertions.assertThrows(AddressException.class, () -> {
            Address.encode((byte[]) null, 1);
        });
        Assertions.assertThrows(AddressException.class, () -> {
            Address.encode((String) null, 1);
        });
        Assertions.assertThrows(AddressException.class, () -> {
            Address.encode("invalid len".getBytes(), 1);
        });
//
//        // decode: null, without :, invalid base32, invalid length, invalid checksum
        Assertions.assertThrows(AddressException.class, () -> {
            Address.decode(null);
        });
        Assertions.assertThrows(AddressException.class, () -> {
            Address.decode("012345");
        });
        Assertions.assertThrows(AddressException.class, () -> {
            Address.decode("cfx:0206ujfsa1a11uuecwen3xytdmp8f03v14ksvfy");
        });
        Assertions.assertThrows(AddressException.class, () -> {
            Address.decode("cfx:0206ujfsa1a11uuecwen3xytdmp8f03v14ksvfyl");
        });
        Assertions.assertThrows(AddressException.class, () -> {
            Address.decode("cfx:0206ujfsa1a");
        });
        Assertions.assertThrows(AddressException.class, () -> {
            Address.decode("cfx:0048g000000000000000000000000000087t3jt2fd");
        });
        // Non-zero CIP-37 version byte (0x01) with valid checksum must be rejected
        Assertions.assertThrows(AddressException.class, () -> {
            Address.decode("cfx:aerc9abycue0hhzgyrr53m6cxedgccrmmy52rdapsg");
        });
        // Verbose address with mismatched type segment must be rejected
        Assertions.assertThrows(AddressException.class, () -> {
            Address.decode("CFX:TYPE.CONTRACT:AARC9ABYCUE0HHZGYRR53M6CXEDGCCRMMYYBJGH4XG");
        });
        // Malformed netXXX prefix must throw AddressException, not NumberFormatException
        Assertions.assertThrows(AddressException.class, () -> {
            new Address("netabc:aarc9abycue0hhzgyrr53m6cxedgccrmmyybjgh4xg");
        });
    }

    @Test
    @DisplayName("Address equals and hashCode consistency")
    void addressEqualsHashCodeTest() {
        Address a1 = new Address("cfx:aarc9abycue0hhzgyrr53m6cxedgccrmmyybjgh4xg");
        Address a2 = new Address("0x1a2f80341409639ea6a35bbcab8299066109aa55", 1029);
        assertEquals(a1, a2);
        assertEquals(a1.hashCode(), a2.hashCode());
    }

    @Test
    @DisplayName("Address decode supports unsigned 32-bit network IDs and rejects overflow")
    void addressUnsignedNetIdDecodeTest() {
        String net2147483648 = "net2147483648:aarc9abycue0hhzgyrr53m6cxedgccrmmym1gda1sn";
        String netMaxUint32 = "net4294967295:aarc9abycue0hhzgyrr53m6cxedgccrmmydb77u498";
        String netOverflow = "net4294967296:aarc9abycue0hhzgyrr53m6cxedgccrmmy9djufdew";

        assertTrue(Address.isValid(net2147483648));
        assertEquals("0x1a2f80341409639ea6a35bbcab8299066109aa55", Address.decode(net2147483648));
        assertTrue(Address.isValid(netMaxUint32));
        assertEquals("0x1a2f80341409639ea6a35bbcab8299066109aa55", Address.decode(netMaxUint32));
        assertFalse(Address.isValid(netOverflow));
        Assertions.assertThrows(AddressException.class, () -> Address.decode(netOverflow));
    }

    @Test
    @DisplayName("Address encode/decode is independent of JVM default locale")
    void addressTurkishLocaleTest() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(new Locale("tr", "TR"));
            String verboseBuiltin = "CFXTEST:TYPE.BUILTIN:AAEJUAAAAAAAAAAAAAAAAAAAAAAAAAAAAJH3DW3CTN";
            assertEquals("0x0888000000000000000000000000000000000002", Address.decode(verboseBuiltin));
            assertEquals(verboseBuiltin, Address.encode("0x0888000000000000000000000000000000000002", 1, true));
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    @DisplayName("Address(hex, netId) normalizes bare hex and computes identical mapped eSpace address")
    void bareHexMappedEvmAddressTest() {
        Address prefixed = new Address("0x1a2f80341409639ea6a35bbcab8299066109aa55", 1029);
        Address bare = new Address("1a2f80341409639ea6a35bbcab8299066109aa55", 1029);
        Address upper = new Address("0X1A2F80341409639EA6A35BBCAB8299066109AA55", 1029);

        assertEquals(prefixed.getHexAddress(), bare.getHexAddress());
        assertEquals(prefixed.getHexAddress(), upper.getHexAddress());
        assertEquals(prefixed.getMappedEVMSpaceAddress(), bare.getMappedEVMSpaceAddress());
        assertEquals(prefixed.getMappedEVMSpaceAddress(), upper.getMappedEVMSpaceAddress());
        assertEquals("0x4d2D1CD26a4da4AfC8d9eB1949d5919Cc3ad25c0", bare.getMappedEVMSpaceAddress());
    }

    @Test
    @DisplayName("getABIAddress(expectedNetId) rejects cross-network address")
    void abiAddressExpectedNetworkTest() {
        Address mainnetAddr = new Address("0x13d2ba4ed43542e7c54fbb6c5fccb9f269c1f94c", 1029);
        Address testnetAddr = new Address("0x13d2ba4ed43542e7c54fbb6c5fccb9f269c1f94c", 1);

        assertEquals(mainnetAddr.getABIAddress(), mainnetAddr.getABIAddress(1029));
        Assertions.assertThrows(IllegalArgumentException.class, () -> testnetAddr.getABIAddress(1029));
        Assertions.assertThrows(IllegalArgumentException.class, () -> mainnetAddr.getABIAddress(1));
    }
}
