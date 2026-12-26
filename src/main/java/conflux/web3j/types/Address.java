package conflux.web3j.types;

import java.util.Arrays;
import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonValue;
import com.google.common.io.BaseEncoding;
import com.google.common.primitives.Bytes;

import conflux.web3j.contract.abi.DecodeUtil;
import conflux.web3j.crypto.ConfluxBase32;

import org.web3j.crypto.Hash;
import org.web3j.crypto.Keys;
import org.web3j.utils.Numeric;

public class Address {
    private final String address;  // base32Check address
    private final String hexAddress;
    private final int netId;
    private final AddressType addressType;

    /*
    * @param address {string} Pass a new Conflux address
    * */
    public Address(String address) throws AddressException {
        String hexAddress = Address.decode(address);
        this.hexAddress = hexAddress;
        this.addressType = Address.addressType(hexAddress);
        this.netId = Address.decodeNetId(address.split(Address.DELIMITER)[0]);
        this.address = encode(hexAddress, this.netId);
    }

    public Address(String hexAddress, int netId) throws AddressException {
        if (hexAddress == null) {
            throw new AddressException("Invalid argument");
        }
        byte[] addressBuffer = addressBufferFromHex(hexAddress);
        this.address = Address.encode(addressBuffer, netId);
        this.addressType = Address.addressType(addressBuffer);
        this.netId = netId;
        this.hexAddress = "0x" + BaseEncoding.base16().encode(addressBuffer).toLowerCase(Locale.ROOT);
    }

    public Address(byte[] addressBuffer, int netId) throws AddressException {
        this.address = Address.encode(addressBuffer, netId);
        this.addressType = Address.addressType(addressBuffer);
        this.netId = netId;
        this.hexAddress = "0x" + BaseEncoding.base16().encode(addressBuffer).toLowerCase(Locale.ROOT);
    }
    
    public static Address decodeABI(String encoded, int netId) {
    	String hex = DecodeUtil.decode(encoded, org.web3j.abi.datatypes.Address.class);
    	return new Address(hex, netId);
    }

    @JsonValue
    public String getAddress() {
        return address;
    }

    public String getVerboseAddress() {
        return encode(hexAddress, netId, true);
    }

    public int getNetworkId() {
        return netId;
    }

    public AddressType getType() {
        return addressType;
    }

    public String getHexAddress() {
        return hexAddress;
    }

    public String getMappedEVMSpaceAddress() {
        String hexAddr = Numeric.cleanHexPrefix(this.getHexAddress());
        byte[] t = Hash.sha3(Numeric.hexStringToByteArray(hexAddr));

        byte[] mappedBuf = new byte[20];
		System.arraycopy(t, t.length - 20, mappedBuf, 0, 20);

        return Keys.toChecksumAddress("0x" + BaseEncoding.base16().encode(mappedBuf));
    }

    public org.web3j.abi.datatypes.Address getABIAddress() {
        return new org.web3j.abi.datatypes.Address(this.hexAddress);
    }

    public org.web3j.abi.datatypes.Address getABIAddress(int expectedNetId) {
        if (this.netId != expectedNetId) {
            throw new IllegalArgumentException(
                    String.format("Address networkId (%d) does not match expected networkId (%d)",
                            this.netId, expectedNetId));
        }
        return this.getABIAddress();
    }

    public String toString() {
//        String formatStr = "{netId = %d, hexAddress = %s, address = %s}";
//        return String.format(formatStr, this.netId, this.hexAddress, this.address);
        return this.address;
    }

    public String getValue() {
        return hexAddress;
    }

    public String getTypeAsString() {
        return "address";
    }

    // CIP37 specification: https://github.com/Conflux-Chain/CIPs/blob/master/CIPs/cip-37.md
    // static methods used to convert from hex to cfx address and vice
    public static final int NETWORK_ID_MAINNET = 1029;
    public static final int NETWORK_ID_TESTNET = 1;

    public static final String NETWORK_MAIN = "cfx";
    public static final String NETWORK_TEST = "cfxtest";
    public static final String NETWORK_LOCAL_PREFIX = "net";

    public static final byte[] ADDRESS_NULL = new byte[20];

    private static final byte VERSION_BYTE = 0x00;
    private static final int CHECKSUM_LEN = 8;
    private static final int HEX_BUFFER_LEN = 20;
    private static final int HEX_PREFIX_LEN = 2;
    private static final String HEX_PREFIX = "0X";
    private static final String DELIMITER = ":";
    private static final byte[] CHECKSUM_TEMPLATE = new byte[8];
    private static final long NET_ID_LIMIT = 0xFFFFFFFFL;  // 4294967295L
    private static final int CFX_ADDRESS_CHAR_LENGTH = 42;

    public static String encode(byte[] hexBuf, int netId) throws AddressException {
        if(hexBuf == null || hexBuf.length != HEX_BUFFER_LEN) {
            throw new AddressException("hexBuf is null or length is not 20");
        }
        StringBuilder strBuilder = new StringBuilder();
        String chainPrefix = encodeNetId(netId);
        String payload = ConfluxBase32.encode(encodePayload(hexBuf));
        strBuilder.append(chainPrefix);
        strBuilder.append(DELIMITER);
        strBuilder.append(payload);
        strBuilder.append(createCheckSum(chainPrefix, payload));
        return strBuilder.toString();
    }

    public static String encode(String hexAddress, int netId) throws AddressException {
        if(hexAddress == null) {
            throw new AddressException("Invalid argument");
        }
        return encode(addressBufferFromHex(hexAddress), netId);
    }

    public static String encode(String hexString, int chainId, boolean verbose)  throws AddressException {
        String shortAddress = encode(hexString, chainId);
        if (!verbose) {
            return shortAddress;
        }
        String[] parts = shortAddress.split(DELIMITER);
        String typeStr = "type." + addressType(hexString);
        return String.join(DELIMITER, parts[0], typeStr , parts[1]).toUpperCase(Locale.ROOT);
    }

    public static String decode(String cfxAddress) throws AddressException {
        if(cfxAddress == null || !haveNetworkPrefix(cfxAddress)) {
            throw new AddressException("Invalid argument");
        }
        cfxAddress = cfxAddress.toLowerCase(Locale.ROOT);
        String[] parts = cfxAddress.split(DELIMITER, -1);
        if (parts.length != 2 && parts.length != 3) {
            throw new AddressException("Address should have two or three parts");
        }
        String network = parts[0];
        decodeNetIdAsLong(network);
        String payloadWithSum = parts[parts.length-1];
        if (!ConfluxBase32.isValid(payloadWithSum)) {
            throw new AddressException("Input contain invalid base32 chars");
        }
        if (payloadWithSum.length() != CFX_ADDRESS_CHAR_LENGTH) {
            throw new AddressException("Address payload should have 42 chars");
        }
        String sum = payloadWithSum.substring(payloadWithSum.length()-CHECKSUM_LEN);
        String payload = payloadWithSum.substring(0, payloadWithSum.length()-CHECKSUM_LEN);
        if (!sum.equals(createCheckSum(network, payload))) {
            throw new AddressException("Invalid checksum");
        }
        byte[] raw = ConfluxBase32.decode(payload);
        if (raw.length != HEX_BUFFER_LEN + 1 || raw[0] != VERSION_BYTE) {
            throw new AddressException("Can not recognize version byte");
        }
        String hexAddress = (HEX_PREFIX + BaseEncoding.base16().encode(raw).substring(HEX_PREFIX_LEN)).toLowerCase(Locale.ROOT);
        if (parts.length == 3) {
            String expectedType = "type." + addressType(hexAddress).getValue();
            if (!parts[1].equals(expectedType)) {
                throw new AddressException("Invalid address type segment");
            }
        }
        return hexAddress;
    }

    public static boolean isValid(String cfxAddressStr) {
        try {
            Address.decode(cfxAddressStr);
            return true;
        } catch(Exception e) {
            return false;
        }
    }

    public static boolean haveNetworkPrefix(String cfxAddressStr) {
        cfxAddressStr = cfxAddressStr.toLowerCase(Locale.ROOT);
        return cfxAddressStr.startsWith(NETWORK_MAIN) || cfxAddressStr.startsWith(NETWORK_TEST) || cfxAddressStr.startsWith(NETWORK_LOCAL_PREFIX);
    }

    public static String normalizeBase32Address(String address, int netId) throws AddressException {
        if(isValid(address)) {
            return address;
        }
        return encode(address, netId);
    }

    public static String normalizeHexAddress(String address) throws AddressException {
        if(address == null) {
            throw new AddressException("Invalid argument");
        }
        if(haveNetworkPrefix(address)) {
            return decode(address);
        }
        return address;
    }

    private static byte[] encodePayload(byte[] addressBuf) {
        return Bytes.concat(new byte[]{VERSION_BYTE}, addressBuf);
    }

//    private static byte[] decodePayload(byte[] payload) throws AddressException {
//        if(payload.length <= 1 || payload[0] != VERSION_BYTE) {
//            throw new AddressException("Can not recognize version byte");
//        }
//        return Arrays.copyOfRange(payload, 1, payload.length);
//    }

    private static byte[] addressBufferFromHex(String hexAddress) throws AddressException {
        hexAddress = hexAddress.toUpperCase(Locale.ROOT);
        if (hexAddress.startsWith(HEX_PREFIX)) {
            hexAddress = hexAddress.substring(HEX_PREFIX_LEN);
        }
        byte[] buf = BaseEncoding.base16().decode(hexAddress);
        if (buf.length != HEX_BUFFER_LEN) {
            throw new AddressException("hex buffer length should be 20");
        }
        return buf;
    }

    private static byte[] prefixToWords(String prefix) {
        byte[] result = prefix.getBytes();
        for(int i = 0; i < result.length; i++) {
            result[i] = (byte)(result[i] & 0x1f);
        }
        return result;
    }

    private static String createCheckSum(String chainPrefix, String payload) throws AddressException {
        byte[] prefixBuf = prefixToWords(chainPrefix);
        byte[] delimiterBuf = new byte[]{0};  // use 0
        byte[] payloadBuf = ConfluxBase32.decodeWords(payload);
        long n = polyMod(Bytes.concat(prefixBuf, delimiterBuf, payloadBuf, CHECKSUM_TEMPLATE));
        return ConfluxBase32.encode(checksumBytes(n));
    }

    private static String encodeNetId(int netId) throws AddressException {
        if(netId <= 0) {
            throw new AddressException("chainId should be passed as in range [1, 0xFFFFFFFF]");
        }
        switch (netId) {
            case NETWORK_ID_MAINNET:
                return NETWORK_MAIN;
            case NETWORK_ID_TESTNET:
                return NETWORK_TEST;
            default:
                return NETWORK_LOCAL_PREFIX + netId;
        }
    }

    private static long decodeNetIdAsLong(String prefix) throws AddressException {
        prefix = prefix.toLowerCase(Locale.ROOT);
        switch (prefix) {
            case NETWORK_MAIN:
                return NETWORK_ID_MAINNET;
            case NETWORK_TEST:
                return NETWORK_ID_TESTNET;
            default:
                if (!prefix.startsWith(NETWORK_LOCAL_PREFIX)) {
                    throw new AddressException("netId prefix should be passed by 'cfx', 'cfxtest' or 'net[n]'");
                }
                String netIdStr = prefix.substring(3);
                if (!netIdStr.matches("[1-9]\\d*")) {
                    throw new AddressException("Invalid netId prefix: " + prefix);
                }
                long netId;
                try {
                    netId = Long.parseLong(netIdStr);
                } catch (NumberFormatException e) {
                    throw new AddressException("Invalid netId prefix: " + prefix);
                }
                if (netId > NET_ID_LIMIT) {
                    throw new AddressException("Invalid netId prefix: " + prefix);
                }
                if (netId == 1L || netId == 1029L) {
                    throw new AddressException("net1 or net1029 are invalid");
                }
                return netId;
        }
    }

    private static int decodeNetId(String prefix) throws AddressException {
        long netId = decodeNetIdAsLong(prefix);
        if (netId > Integer.MAX_VALUE) {
            throw new AddressException("netId exceeds signed 32-bit int range: " + prefix);
        }
        return (int) netId;
    }

    private static AddressType addressType(String hexAddress) throws AddressException {
        byte[] buf = addressBufferFromHex(hexAddress);
        return addressType(buf);
    }

    private static AddressType addressType(byte[] addressBuffer) throws AddressException {
        if (Arrays.equals(addressBuffer, ADDRESS_NULL)) return AddressType.Null;
        switch (addressBuffer[0] & 0xf0) {
            case 0x00:
                return AddressType.Builtin;
            case 0x10:
                return AddressType.User;
            case 0x80:
                return AddressType.Contract;
            default:
                return AddressType.Unknown;
        }
    }

    private static byte[] checksumBytes(long data) {
        return new byte[]{
                (byte) ((data >> 32) & 0xff),
                (byte) ((data >> 24) & 0xff),
                (byte) ((data >> 16) & 0xff),
                (byte) ((data >> 8) & 0xff),
                (byte) ((data) & 0xff),
        };
    }

    private static long polyMod(byte[] data) {
        long c = 1L;
        for (byte datum : data) {
            byte c0 = (byte) (c >> 35);
            c = ((c & Long.decode("0x07ffffffff")) << 5) ^ datum;
            if ((c0 & 0x01) != 0) c ^= Long.decode("0x98f2bc8e61");
            if ((c0 & 0x02) != 0) c ^= Long.decode("0x79b76d99e2");
            if ((c0 & 0x04) != 0) c ^= Long.decode("0xf33e5fb3c4");
            if ((c0 & 0x08) != 0) c ^= Long.decode("0xae2eabe2a8");
            if ((c0 & 0x10) != 0) c ^= Long.decode("0x1e4f43e470");
        }
        return c ^ 1;
    }
    
    @Override
    public boolean equals(Object obj) {
    	if (this == obj) {
			return true;
		}
    	
    	if (!(obj instanceof Address)) {
			return false;
		}
    	
    	Address other = (Address) obj;
    	
    	return this.address.equalsIgnoreCase(other.address);
    }

    @Override
    public int hashCode() {
        return this.address.toLowerCase().hashCode();
    }
    
}
