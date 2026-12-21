package conflux.web3j.crypto;

import conflux.web3j.types.AddressType;
import org.web3j.crypto.ECDSASignature;
import org.web3j.crypto.ECKeyPair;
import org.web3j.crypto.Hash;
import org.web3j.crypto.Keys;

import java.math.BigInteger;

import static org.web3j.crypto.Sign.signMessage;
import static org.web3j.crypto.Sign.SignatureData;

public class Sign {
    static final String MESSAGE_PREFIX = "\u0019Conflux Signed Message:\n";

    static byte[] getConfluxMessagePrefix(int messageLength) {
        return MESSAGE_PREFIX.concat(String.valueOf(messageLength)).getBytes();
    }

    public static byte[] getConfluxMessageHash(byte[] message) {
        byte[] prefix = getConfluxMessagePrefix(message.length);

        byte[] result = new byte[prefix.length + message.length];
        System.arraycopy(prefix, 0, result, 0, prefix.length);
        System.arraycopy(message, 0, result, prefix.length, message.length);

        return Hash.sha3(result);
    }

    public static SignatureData signPrefixedMessage(byte[] message, ECKeyPair keyPair) {
        return signMessage(getConfluxMessageHash(message), keyPair, false);
    }

    public static String recoverSignature(SignatureData sd, byte[] data, String address) {
        if (sd == null || data == null || sd.getV() == null || sd.getV().length != 1
                || sd.getR() == null || sd.getS() == null) {
            return null;
        }

        int v = Byte.toUnsignedInt(sd.getV()[0]);
        int recId = v >= 27 ? v - 27 : v;
        if (recId > 3) {
            return null;
        }

        BigInteger r = new BigInteger(1, sd.getR());
        BigInteger s = new BigInteger(1, sd.getS());
        BigInteger curveN = org.web3j.crypto.Sign.CURVE_PARAMS.getN();
        if (r.signum() <= 0 || r.compareTo(curveN) >= 0 || s.signum() <= 0 || s.compareTo(curveN) >= 0) {
            return null;
        }

        BigInteger publicKey =
                org.web3j.crypto.Sign.recoverFromSignature(
                        recId,
                        new ECDSASignature(r, s),
                        data);

        if (publicKey == null) {
            return null;
        }

        String addressRecovered = AddressType.User.normalize(Keys.getAddress(publicKey));
        if (address != null && !addressRecovered.equalsIgnoreCase(address)) {
            return null;
        }

        return addressRecovered;
    }
}
