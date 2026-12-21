package conflux.web3j.crypto;

import conflux.web3j.types.AddressType;
import org.junit.jupiter.api.Test;
import org.web3j.crypto.*;
import org.web3j.crypto.Sign;
import org.web3j.utils.Numeric;

import java.io.IOException;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ECRecoverTest {
    private String getAddress() {
        return AddressType.User.normalize(Keys.getAddress(SampleKeys.KEY_PAIR.getPublicKey()));
    }


    @Test
    public void testSignAndRecoverMessage() {
        String message = "v0G9u7huK4mJb2K1";

        byte[] msgHash = conflux.web3j.crypto.Sign.getConfluxMessageHash(message.getBytes());

        Sign.SignatureData sign = conflux.web3j.crypto.Sign.signPrefixedMessage(message.getBytes(), SampleKeys.KEY_PAIR);

        String recoverAddress = conflux.web3j.crypto.Sign.recoverSignature(sign, msgHash, getAddress());
        assertEquals(recoverAddress, getAddress());
    }

    @Test
    public void testRecoverTyped() throws IOException {
        StructuredDataTests t = new StructuredDataTests();
        String msg = t.getResource(
                "build/resources/test/"
                        + "structured_data_json_files/ValidStructuredData.json");
        StructuredDataEncoder dataEncoder = new StructuredDataEncoder(msg);

        //signature comes from `fluent`
        String signature =
                "0x371ef48d63082d3875fee13b392c5b6a7449aa638921cb9f3d419f5b6a817ba754d085965fb3a041c3b178d3ae3798ea322ae74cb687dd699b5f6045c7fe47a91c";

        byte[] signatureBytes = Numeric.hexStringToByteArray(signature);
        byte v = signatureBytes[64];
        if (v < 27) {
            v += 27;
        }

        Sign.SignatureData sd =
                new Sign.SignatureData(
                        v,
                        (byte[]) Arrays.copyOfRange(signatureBytes, 0, 32),
                        (byte[]) Arrays.copyOfRange(signatureBytes, 32, 64));

        String recoverAddress = conflux.web3j.crypto.Sign.recoverSignature(sd, dataEncoder.hashStructuredData(), getAddress());
        assertEquals(recoverAddress, getAddress());
    }

    @Test
    public void testSignAndRecoverTyped() throws IOException {
        StructuredDataTests t = new StructuredDataTests();
        String msg = t.getResource(
                "build/resources/test/"
                        + "structured_data_json_files/ValidStructuredData.json");
        StructuredDataEncoder dataEncoder = new StructuredDataEncoder(msg);
        Sign.SignatureData sign = Sign.signMessage(dataEncoder.hashStructuredData(), SampleKeys.KEY_PAIR, false);

        String recoverAddress = conflux.web3j.crypto.Sign.recoverSignature(sign, dataEncoder.hashStructuredData(), getAddress());
        assertEquals(recoverAddress, getAddress());
    }

    @Test
    public void testRecoverSignatureReturnsNullOnMismatchAndUsesCoreUserType() {
        String message = "v0G9u7huK4mJb2K1";
        byte[] msgHash = conflux.web3j.crypto.Sign.getConfluxMessageHash(message.getBytes());
        Sign.SignatureData sign = conflux.web3j.crypto.Sign.signPrefixedMessage(message.getBytes(), SampleKeys.KEY_PAIR);

        String expected = getAddress();
        assertTrue(expected.startsWith("0x1"));
        assertEquals(expected, conflux.web3j.crypto.Sign.recoverSignature(sign, msgHash, expected));
        assertEquals(expected, conflux.web3j.crypto.Sign.recoverSignature(sign, msgHash, null));
        assertNull(conflux.web3j.crypto.Sign.recoverSignature(sign, msgHash, "0x1000000000000000000000000000000000000001"));
    }

    @Test
    public void testRecoverSignatureRejectsMultiByteOrOutOfRangeV() {
        String message = "v0G9u7huK4mJb2K1";
        byte[] msgHash = conflux.web3j.crypto.Sign.getConfluxMessageHash(message.getBytes());
        Sign.SignatureData sign = conflux.web3j.crypto.Sign.signPrefixedMessage(message.getBytes(), SampleKeys.KEY_PAIR);

        byte validV = sign.getV()[0];
        Sign.SignatureData overflowV = new Sign.SignatureData(
                new byte[]{1, 0, 0, 0, validV}, sign.getR(), sign.getS());
        assertNull(conflux.web3j.crypto.Sign.recoverSignature(overflowV, msgHash, null));

        Sign.SignatureData multiByteV = new Sign.SignatureData(
                new byte[]{0, validV}, sign.getR(), sign.getS());
        assertNull(conflux.web3j.crypto.Sign.recoverSignature(multiByteV, msgHash, null));

        Sign.SignatureData outOfRangeV = new Sign.SignatureData(
                new byte[]{4}, sign.getR(), sign.getS());
        assertNull(conflux.web3j.crypto.Sign.recoverSignature(outOfRangeV, msgHash, null));
    }

    @Test
    public void testRecoverSignatureRejectsInvalidRS() {
        String message = "v0G9u7huK4mJb2K1";
        byte[] msgHash = conflux.web3j.crypto.Sign.getConfluxMessageHash(message.getBytes());
        Sign.SignatureData sign = conflux.web3j.crypto.Sign.signPrefixedMessage(message.getBytes(), SampleKeys.KEY_PAIR);

        byte[] zero32 = new byte[32];
        byte[] curveN = Sign.CURVE_PARAMS.getN().toByteArray();

        assertNull(conflux.web3j.crypto.Sign.recoverSignature(
                new Sign.SignatureData(sign.getV(), sign.getR(), zero32), msgHash, null));
        assertNull(conflux.web3j.crypto.Sign.recoverSignature(
                new Sign.SignatureData(sign.getV(), zero32, sign.getS()), msgHash, null));
        assertNull(conflux.web3j.crypto.Sign.recoverSignature(
                new Sign.SignatureData(sign.getV(), curveN, sign.getS()), msgHash, null));
        assertNull(conflux.web3j.crypto.Sign.recoverSignature(
                new Sign.SignatureData(sign.getV(), sign.getR(), curveN), msgHash, null));
    }
}
