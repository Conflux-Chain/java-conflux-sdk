package conflux.web3j.crypto;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.web3j.utils.Numeric;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.math.BigInteger;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.*;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

public class StructuredDataTests {
    private static String jsonMessageString;

    @BeforeEach
    public void validSetUp() throws IOException, RuntimeException {
        String validStructuredDataJSONFilePath =
                "build/resources/test/" + "structured_data_json_files/ValidStructuredData.json";
        jsonMessageString = getResource(validStructuredDataJSONFilePath);
    }

    public String getResource(String jsonFile) throws IOException {
        return new String(
                Files.readAllBytes(Paths.get(jsonFile).toAbsolutePath()), StandardCharsets.UTF_8);
    }

    @Test
    public void testGetDependencies() throws IOException, RuntimeException {
        StructuredDataEncoder dataEncoder = new StructuredDataEncoder(jsonMessageString);
        Set<String> deps =
                dataEncoder.getDependencies(dataEncoder.jsonMessageObject.getPrimaryType());

        Set<String> depsExpected = new HashSet<>();
        depsExpected.add("Mail");
        depsExpected.add("Person");

        assertEquals(deps, depsExpected);
    }

    @Test
    public void testEncodeType() throws IOException, RuntimeException {
        StructuredDataEncoder dataEncoder = new StructuredDataEncoder(jsonMessageString);
        String expectedTypeEncoding =
                "Mail(Person from,Person to,string contents)"
                        + "Person(string name,address wallet)";

        assertEquals(
                dataEncoder.encodeType(dataEncoder.jsonMessageObject.getPrimaryType()),
                expectedTypeEncoding);
    }

    @Test
    public void testTypeHash() throws IOException, RuntimeException {
        StructuredDataEncoder dataEncoder = new StructuredDataEncoder(jsonMessageString);
        String expectedTypeHashHex =
                "0xa0cedeb2dc280ba39b857546d74f5549c" + "3a1d7bdc2dd96bf881f76108e23dac2";

        assertEquals(
                Numeric.toHexString(
                        dataEncoder.typeHash(dataEncoder.jsonMessageObject.getPrimaryType())),
                expectedTypeHashHex);
    }

    @SuppressWarnings("unchecked")
    @Test
    public void testEncodeData() throws RuntimeException, IOException {
        StructuredDataEncoder dataEncoder = new StructuredDataEncoder(jsonMessageString);
        byte[] encodedData =
                dataEncoder.encodeData(
                        dataEncoder.jsonMessageObject.getPrimaryType(),
                        (HashMap<String, Object>) dataEncoder.jsonMessageObject.getMessage());
        String expectedDataEncodingHex =
                "0xa0cedeb2dc280ba39b857546d74f5549c3a1d7bd"
                        + "c2dd96bf881f76108e23dac2fc71e5fa27ff56c350aa531bc129ebdf613b772b6"
                        + "604664f5d8dbe21b85eb0c8cd54f074a4af31b4411ff6a60c9719dbd559c221c8"
                        + "ac3492d9d872b041d703d1b5aadf3154a261abdd9086fc627b61efca26ae57027"
                        + "01d05cd2305f7c52a2fc8";

        assertEquals(Numeric.toHexString(encodedData), expectedDataEncodingHex);
    }

    @SuppressWarnings("unchecked")
    @Test
    public void testHashData() throws RuntimeException, IOException {
        StructuredDataEncoder dataEncoder = new StructuredDataEncoder(jsonMessageString);
        byte[] dataHash =
                dataEncoder.hashMessage(
                        dataEncoder.jsonMessageObject.getPrimaryType(),
                        (HashMap<String, Object>) dataEncoder.jsonMessageObject.getMessage());
        String expectedMessageStructHash =
                "0xc52c0ee5d84264471806290a3f2c4cecf" + "c5490626bf912d01f240d7a274b371e";

        assertEquals(Numeric.toHexString(dataHash), expectedMessageStructHash);
    }

    @Test
    public void testHashDomain() throws RuntimeException, IOException {
        StructuredDataEncoder dataEncoder = new StructuredDataEncoder(jsonMessageString);
        byte[] structHashDomain = dataEncoder.hashDomain();
        String expectedDomainStructHash =
                "0x08d4df1fd1a7d9c1a27a86b3b19b3258bd6f07d9ed1b88f52705f12453a4a5a1";

        assertEquals(Numeric.toHexString(structHashDomain), expectedDomainStructHash);
    }

    @Test
    public void testHashStructuredMessage() throws RuntimeException, IOException {
        StructuredDataEncoder dataEncoder = new StructuredDataEncoder(jsonMessageString);
        byte[] hashStructuredMessage = dataEncoder.hashStructuredData();
        String expectedDomainStructHash =
                "0xf930c72ca47e411d8671f3bee80e1d7594cd17a04355b15db5f11c2aba0a54e9";

        assertEquals(Numeric.toHexString(hashStructuredMessage), expectedDomainStructHash);
    }

    // CIP23
    @Test
    public void testValidTypedStructure() throws IOException {
        StructuredDataEncoder dataEncoder =
                new StructuredDataEncoder(
                        getResource(
                                "build/resources/test/"
                                        + "structured_data_json_files/ValidStructuredData.json"));

        assertEquals(
                "0xf930c72ca47e411d8671f3bee80e1d7594cd17a04355b15db5f11c2aba0a54e9",
                Numeric.toHexString(dataEncoder.hashStructuredData()));
    }

    @Test
    public void testGetArrayDimensionsFromData() throws RuntimeException, IOException {
        StructuredDataEncoder dataEncoder = new StructuredDataEncoder(jsonMessageString);
        // [[1, 2, 3], [4, 5, 6]]
        List<Object> testArrayData1 = new ArrayList<>();
        testArrayData1.add(new ArrayList<>(Arrays.asList("1", "2", "3")));
        testArrayData1.add(new ArrayList<>(Arrays.asList("4", "5", "6")));
        List<Integer> expectedDimensions1 =
                new ArrayList<Integer>() {
                    {
                        add(2);
                        add(3);
                    }
                };
        assertEquals(dataEncoder.getArrayDimensionsFromData(testArrayData1), expectedDimensions1);

        // [[1, 2, 3]]
        List<Object> testArrayData2 = new ArrayList<>();
        testArrayData2.add(new ArrayList<>(Arrays.asList("1", "2", "3")));
        List<Integer> expectedDimensions2 =
                new ArrayList<Integer>() {
                    {
                        add(1);
                        add(3);
                    }
                };
        assertEquals(dataEncoder.getArrayDimensionsFromData(testArrayData2), expectedDimensions2);

        // [1, 2, 3]
        List<Object> testArrayData3 =
                new ArrayList<Object>() {
                    {
                        add("1");
                        add("2");
                        add("3");
                    }
                };
        List<Integer> expectedDimensions3 =
                new ArrayList<Integer>() {
                    {
                        add(3);
                    }
                };
        assertEquals(dataEncoder.getArrayDimensionsFromData(testArrayData3), expectedDimensions3);

        // [[[1, 2], [3, 4], [5, 6]], [[7, 8], [9, 10], [11, 12]]]
        List<Object> testArrayData4 = new ArrayList<>();
        testArrayData4.add(
                new ArrayList<Object>() {
                    {
                        add(new ArrayList<>(Arrays.asList("1", "2")));
                        add(new ArrayList<>(Arrays.asList("3", "4")));
                        add(new ArrayList<>(Arrays.asList("5", "6")));
                    }
                });
        testArrayData4.add(
                new ArrayList<Object>() {
                    {
                        add(new ArrayList<>(Arrays.asList("7", "8")));
                        add(new ArrayList<>(Arrays.asList("9", "10")));
                        add(new ArrayList<>(Arrays.asList("11", "12")));
                    }
                });
        List<Integer> expectedDimensions4 =
                new ArrayList<Integer>() {
                    {
                        add(2);
                        add(3);
                        add(2);
                    }
                };
        assertEquals(dataEncoder.getArrayDimensionsFromData(testArrayData4), expectedDimensions4);
    }

    @Test
    public void testFlattenMultidimensionalArray() throws IOException, RuntimeException {
        StructuredDataEncoder dataEncoder = new StructuredDataEncoder(jsonMessageString);
        // [[1, 2, 3], [4, 5, 6]]
        List<Object> testArrayData1 = new ArrayList<>();
        testArrayData1.add(new ArrayList<>(Arrays.asList(1, 2, 3)));
        testArrayData1.add(new ArrayList<>(Arrays.asList(4, 5, 6)));
        List<Integer> expectedFlatArray1 =
                new ArrayList<Integer>() {
                    {
                        add(1);
                        add(2);
                        add(3);
                        add(4);
                        add(5);
                        add(6);
                    }
                };
        assertEquals(dataEncoder.flattenMultidimensionalArray(testArrayData1), expectedFlatArray1);

        // [[1, 2, 3]]
        List<Object> testArrayData2 = new ArrayList<>();
        testArrayData2.add(new ArrayList<>(Arrays.asList(1, 2, 3)));
        List<Integer> expectedFlatArray2 =
                new ArrayList<Integer>() {
                    {
                        add(1);
                        add(2);
                        add(3);
                    }
                };
        assertEquals(dataEncoder.flattenMultidimensionalArray(testArrayData2), expectedFlatArray2);

        // [1, 2, 3]
        List<Object> testArrayData3 =
                new ArrayList<Object>() {
                    {
                        add(1);
                        add(2);
                        add(3);
                    }
                };
        List<Integer> expectedFlatArray3 =
                new ArrayList<Integer>() {
                    {
                        add(1);
                        add(2);
                        add(3);
                    }
                };
        assertEquals(dataEncoder.flattenMultidimensionalArray(testArrayData3), expectedFlatArray3);

        // [[[1, 2], [3, 4], [5, 6]], [[7, 8], [9, 10], [11, 12]]]
        List<Object> testArrayData4 = new ArrayList<>();
        testArrayData4.add(
                new ArrayList<Object>() {
                    {
                        add(new ArrayList<>(Arrays.asList(1, 2)));
                        add(new ArrayList<>(Arrays.asList(3, 4)));
                        add(new ArrayList<>(Arrays.asList(5, 6)));
                    }
                });
        testArrayData4.add(
                new ArrayList<Object>() {
                    {
                        add(new ArrayList<>(Arrays.asList(7, 8)));
                        add(new ArrayList<>(Arrays.asList(9, 10)));
                        add(new ArrayList<>(Arrays.asList(11, 12)));
                    }
                });
        List<Integer> expectedFlatArray4 =
                new ArrayList<Integer>() {
                    {
                        add(1);
                        add(2);
                        add(3);
                        add(4);
                        add(5);
                        add(6);
                        add(7);
                        add(8);
                        add(9);
                        add(10);
                        add(11);
                        add(12);
                    }
                };
        assertEquals(dataEncoder.flattenMultidimensionalArray(testArrayData4), expectedFlatArray4);
    }

    @Test
    public void testArrayElementEncodingThrowsOnInvalidItem() throws IOException {
        String json = "{"
                + "\"types\":{"
                + "\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"},{\"name\":\"version\",\"type\":\"string\"}],"
                + "\"Transfer\":[{\"name\":\"amounts\",\"type\":\"uint256[]\"}]"
                + "},"
                + "\"primaryType\":\"Transfer\","
                + "\"domain\":{\"name\":\"demo\",\"version\":\"1\"},"
                + "\"message\":{\"amounts\":[\"1\",\"2\",\"zz\"]}"
                + "}";
        StructuredDataEncoder encoder = new StructuredDataEncoder(json);
        assertThrows(RuntimeException.class, encoder::hashStructuredData);
    }

    @Test
    public void testNullFieldEncodedAsTypedZero() throws IOException {
        String json = "{"
                + "\"types\":{"
                + "\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"},{\"name\":\"version\",\"type\":\"string\"}],"
                + "\"Transfer\":[{\"name\":\"amount\",\"type\":\"uint256\"}]"
                + "},"
                + "\"primaryType\":\"Transfer\","
                + "\"domain\":{\"name\":\"demo\",\"version\":\"1\"},"
                + "\"message\":{\"amount\":null}"
                + "}";
        StructuredDataEncoder encoder = new StructuredDataEncoder(json);
        @SuppressWarnings("unchecked")
        byte[] encoded = encoder.encodeData("Transfer", (HashMap<String, Object>) encoder.jsonMessageObject.getMessage());
        // 32 bytes typeHash + 32 bytes zero value
        assertEquals(64, encoded.length);
    }

    @Test
    public void testStringBytesAndBoolArraysNoCollision() throws IOException {
        String base = "{"
                + "\"types\":{"
                + "\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"},{\"name\":\"version\",\"type\":\"string\"}],"
                + "\"Msg\":[{\"name\":\"items\",\"type\":\"%s\"}]"
                + "},"
                + "\"primaryType\":\"Msg\","
                + "\"domain\":{\"name\":\"demo\",\"version\":\"1\"},"
                + "\"message\":{\"items\":%s}"
                + "}";

        byte[] strA = new StructuredDataEncoder(String.format(base, "string[]", "[\"ab\",\"c\"]")).hashStructuredData();
        byte[] strB = new StructuredDataEncoder(String.format(base, "string[]", "[\"a\",\"bc\"]")).hashStructuredData();
        assertNotEquals(Numeric.toHexString(strA), Numeric.toHexString(strB));

        byte[] bytesA = new StructuredDataEncoder(String.format(base, "bytes[]", "[\"0x6162\",\"0x63\"]")).hashStructuredData();
        byte[] bytesB = new StructuredDataEncoder(String.format(base, "bytes[]", "[\"0x61\",\"0x6263\"]")).hashStructuredData();
        assertNotEquals(Numeric.toHexString(bytesA), Numeric.toHexString(bytesB));

        byte[] boolTrue = new StructuredDataEncoder(String.format(base, "bool[]", "[true]")).hashStructuredData();
        byte[] boolFalse = new StructuredDataEncoder(String.format(base, "bool[]", "[false]")).hashStructuredData();
        byte[] boolEmpty = new StructuredDataEncoder(String.format(base, "bool[]", "[]")).hashStructuredData();
        assertNotEquals(Numeric.toHexString(boolTrue), Numeric.toHexString(boolFalse));
        assertNotEquals(Numeric.toHexString(boolFalse), Numeric.toHexString(boolEmpty));
    }

    @Test
    public void testUnprefixedHexRejectedInAddressArray() throws IOException {
        String json = "{"
                + "\"types\":{"
                + "\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"},{\"name\":\"version\",\"type\":\"string\"}],"
                + "\"Msg\":[{\"name\":\"addrs\",\"type\":\"address[]\"}]"
                + "},"
                + "\"primaryType\":\"Msg\","
                + "\"domain\":{\"name\":\"demo\",\"version\":\"1\"},"
                + "\"message\":{\"addrs\":[\"a\"]}"
                + "}";
        StructuredDataEncoder encoder = new StructuredDataEncoder(json);
        assertThrows(RuntimeException.class, encoder::hashStructuredData);
    }

    // Expected hashes in the tests below were generated with the cip-23 JavaScript library (v0.2.0).
    private static String hashMsg(String types, String message) throws IOException {
        String json = "{"
                + "\"types\":{"
                + "\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"},{\"name\":\"version\",\"type\":\"string\"}],"
                + types
                + "},"
                + "\"primaryType\":\"Msg\","
                + "\"domain\":{\"name\":\"demo\",\"version\":\"1\"},"
                + "\"message\":" + message
                + "}";
        return Numeric.toHexString(new StructuredDataEncoder(json).hashStructuredData());
    }

    private static String hashItems(String type, String items) throws IOException {
        return hashMsg(
                "\"Item\":[{\"name\":\"id\",\"type\":\"uint256\"}],"
                        + "\"Msg\":[{\"name\":\"items\",\"type\":\"" + type + "\"}]",
                "{\"items\":" + items + "}");
    }

    @Test
    public void testNullStructInRecursiveType() throws IOException {
        String types = "\"Msg\":[{\"name\":\"name\",\"type\":\"string\"},{\"name\":\"parent\",\"type\":\"Msg\"}]";
        String expected = "0x169be0cb453fa64b64dbe3c42aed68c9a4f137655b1870e4760e85db5843e45b";
        assertEquals(expected, hashMsg(types, "{\"name\":\"a\",\"parent\":null}"));
        assertEquals(expected, hashMsg(types, "{\"name\":\"a\"}"));
        assertEquals("0x293f047804dc170f33a872e1e41d31716c979642d148a35adbd84f40cee02991",
                hashMsg(types, "{\"name\":\"a\",\"parent\":{\"name\":\"b\",\"parent\":null}}"));
    }

    @Test
    public void testNestedArraysHashedPerDimension() throws IOException {
        // Same elements, different shapes: must not collide
        assertEquals("0x200c6850cf5b9efbb133bfb03b63ccdc3a04615dfe4ea4cfa60e5596369bb877",
                hashItems("string[][]", "[[\"a\",\"b\"],[\"c\",\"d\"]]"));
        assertEquals("0x45bf52480186eb3212494207b9212d0037c59ca44393f4faa980a7dd5dc993d5",
                hashItems("string[][]", "[[\"a\",\"b\",\"c\",\"d\"]]"));

        assertEquals("0x3add1f0aa1304edcbbce3f6a9a0b0049ac7d98595ad056c4209b9a726f3346e2",
                hashItems("string[][]", "[[\"a\"],[\"b\",\"c\"]]"));
        assertEquals("0xb0b2f298aa509a9793cf1a26f776f4e82a66ff353bb3cecc823c35d1150791ae",
                hashItems("string[][]", "[]"));
        assertEquals("0x11d75b04d8b8a6b1f6b42c075aec3479339a114120091cf365bf968f30e08808",
                hashItems("Item[][]", "[[{\"id\":1}],[{\"id\":2},{\"id\":3}]]"));
        // One-dimensional arrays are unaffected
        assertEquals("0x91dc2f934b8684a728ccc3f73ee65925ef357378fd69a27d3f73c4cacd0ffabb",
                hashItems("uint256[]", "[1,2,3]"));
    }

    @Test
    public void testFixedArrayDimensions() throws IOException {
        // uint256[2][3] is three arrays of two elements: the last bracket is the outermost dimension
        assertEquals("0x933214c110fdce26fa7fd1ff82d57f0d6d9f9bd33140b5d5f2f2b7b00450592c",
                hashItems("uint256[2][3]", "[[1,2],[3,4],[5,6]]"));
        assertThrows(RuntimeException.class, () -> hashItems("uint256[2][3]", "[[1,2,3],[4,5,6]]"));
        assertThrows(RuntimeException.class, () -> hashItems("uint256[2]", "[1,2,3]"));
        assertThrows(RuntimeException.class, () -> hashItems("uint256[][]", "[1,2]"));
        assertThrows(RuntimeException.class, () -> hashItems("Item[]", "[null]"));
    }

    @Test
    public void testNullFieldsMatchJsLibrary() throws IOException {
        assertEquals("0x636f973f8c3673e2e15c2f05b867d87c44c0fd21edfa2f4e759b7ff7b19ef3cd",
                hashItems("string", "null"));
        assertEquals("0xa42841e77d77659d047373825356d28cf265c8ac2233fb8bdbe998b07ff01142",
                hashItems("bytes", "null"));
        assertEquals("0x8f500b37ee4210b94bf0d885d7ffde00f4095619f24e64cde86a286f31eec1f3",
                hashItems("uint256[]", "null"));
        assertEquals("0x483d40654d5c296d151abdf2b89e13fe6dae0b12cf83b1f144a15bf571c7d5b2",
                hashItems("uint256", "null"));
        assertEquals("0xdde2b91ff5b1ae25f1489f81a8b5c6721319a360fad666e66daa332c3cf5ef23",
                hashItems("address", "null"));
    }

    private static String repeat(String text, int times) {
        return String.join("", Collections.nCopies(times, text));
    }

    @Test
    public void testMalformedArrayTypeRejectedQuickly() {
        String types = "\"Msg\":[{\"name\":\"a\",\"type\":\"a[" + repeat("1", 60) + "\"}]";
        assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> assertThrows(RuntimeException.class, () -> hashMsg(types, "{}")));
    }

    @Test
    public void testLargeTypeGraphHashedQuickly() {
        int size = 1000;
        String fields = repeat("{\"name\":\"f\",\"type\":\"%s\"},", size);
        String types = "\"Msg\":[{\"name\":\"items\",\"type\":\"A[]\"}],"
                + "\"A\":[" + fields.replace("%s", "B") + "{\"name\":\"g\",\"type\":\"B\"}],"
                + "\"B\":[" + fields.replace("%s", "uint8") + "{\"name\":\"g\",\"type\":\"uint8\"}]";
        String message = "{\"items\":[" + repeat("{},", size) + "{}]}";
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> hashMsg(types, message));
    }

    @Test
    public void testStructNamesMustBeIdentifiers() {
        // Would otherwise hash like Order(Inner a,uint256 amount)Inner(uint256 x,uint256 y)
        String forged = "Order(Inner a,uint256 amount)Inner";
        String json = "{\"types\":{\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"}],"
                + "\"%s\":[{\"name\":\"x\",\"type\":\"uint256\"}]},"
                + "\"primaryType\":\"%s\",\"domain\":{\"name\":\"demo\"},\"message\":{\"x\":1}}";
        assertThrows(RuntimeException.class, () -> new StructuredDataEncoder(String.format(json, forged, forged)));
        assertThrows(RuntimeException.class, () -> new StructuredDataEncoder(String.format(json, "Msg", "Other")));
        assertThrows(RuntimeException.class, () -> new StructuredDataEncoder(String.format(json, "Msg\\n", "Msg\\n")));
    }

    @Test
    public void testStructWithoutFields() throws IOException {
        assertEquals("0x89422453437b80d193a292b84511aecfdfa9742cb1c8a372b977b53ea8e9a419", hashMsg("\"Msg\":[]", "{}"));
    }

    @Test
    public void testIntegerRange() throws IOException {
        String max = BigInteger.ONE.shiftLeft(256).subtract(BigInteger.ONE).toString();
        String half = BigInteger.ONE.shiftLeft(255).toString();
        for (String wrap : new String[] {"%s", "[%s]"}) {
            String suffix = wrap.equals("%s") ? "" : "[]";
            assertThrows(RuntimeException.class, () -> hashItems("uint256" + suffix, String.format(wrap, "\"-1\"")));
            assertThrows(RuntimeException.class, () -> hashItems("uint8" + suffix, String.format(wrap, "256")));
            assertThrows(RuntimeException.class, () -> hashItems("int256" + suffix, String.format(wrap, "\"" + half + "\"")));
            assertThrows(RuntimeException.class, () -> hashItems("int8" + suffix, String.format(wrap, "-129")));
            hashItems("uint256" + suffix, String.format(wrap, "\"" + max + "\""));
            hashItems("int256" + suffix, String.format(wrap, "\"-" + half + "\""));
            hashItems("int8" + suffix, String.format(wrap, "-128"));
            hashItems("uint8" + suffix, String.format(wrap, "255"));
        }
        assertEquals("0xe96151c263045198d9467407b198e7a404990e044157446e94f6b679e79f7a3b", hashItems("int8[]", "[-128,127]"));
    }

    @Test
    public void testBytesAndFixedBytesValidation() throws IOException {
        assertThrows(RuntimeException.class, () -> hashItems("bytes[]", "[\"0xgg\"]"));
        assertThrows(RuntimeException.class, () -> hashItems("bytes2[]", "[\"0xgg\"]"));
        assertThrows(RuntimeException.class, () -> hashItems("bytes", "\"0xgg\""));
        assertThrows(RuntimeException.class, () -> hashItems("bytes2", "\"0xgg\""));
        // Non-ASCII / full-width hex characters must be rejected
        assertThrows(RuntimeException.class, () -> hashItems("bytes", "\"0x\\uFF26\\uFF26\""));
        assertThrows(RuntimeException.class, () -> hashItems("bytes1", "\"0x\\uFF26\\uFF26\""));
        assertThrows(RuntimeException.class, () -> hashItems("bytes1[]", "[\"0x\\uFF26\\uFF26\"]"));
        // Short fixed-width bytesN element and odd-length hex must be rejected
        assertThrows(RuntimeException.class, () -> hashItems("bytes2[]", "[\"0x12\"]"));
        assertThrows(RuntimeException.class, () -> hashItems("bytes2[]", "[\"0x123\"]"));
        assertThrows(RuntimeException.class, () -> hashItems("bytes[]", "[\"0x123\"]"));
        assertThrows(RuntimeException.class, () -> hashItems("bytes", "\"0x123\""));
        assertThrows(RuntimeException.class, () -> hashItems("bytes2[]", "[\"0x123456\"]"));
        // Exact length succeeds
        hashItems("bytes2[]", "[\"0x1234\"]");
    }

    @Test
    public void testInvalidIntegerAndFixedBytesWidthsRejectedInSchema() {
        assertThrows(RuntimeException.class, () -> hashItems("uint7[]", "[]"));
        assertThrows(RuntimeException.class, () -> hashItems("uint264[]", "[]"));
        assertThrows(RuntimeException.class, () -> hashItems("int0[]", "[]"));
        assertThrows(RuntimeException.class, () -> hashItems("uint08[]", "[]"));
        assertThrows(RuntimeException.class, () -> hashItems("uint7", "1"));
        assertThrows(RuntimeException.class, () -> hashItems("bytes0[]", "[]"));
        assertThrows(RuntimeException.class, () -> hashItems("bytes33[]", "[]"));
        assertThrows(RuntimeException.class, () -> hashItems("bytes100[]", "[]"));
        assertThrows(RuntimeException.class, () -> hashItems("bytes001[]", "[]"));
        assertThrows(RuntimeException.class, () -> hashItems("UndeclaredType[]", "[]"));
        assertThrows(RuntimeException.class, () -> hashItems("UndeclaredType", "\"0x01\""));
    }

    @Test
    public void testAddressArrayValidation() throws IOException {
        assertThrows(RuntimeException.class, () -> hashItems("address[]", "[\"-1\"]"));
        assertThrows(RuntimeException.class, () -> hashItems("address[]", "[\"0x\"]"));
        assertThrows(RuntimeException.class, () -> hashItems("address[]", "[\"0x10000000000000000000000000000000000000000\"]"));
        // Ambiguous short unprefixed strings must be rejected rather than silently changing meaning
        assertThrows(RuntimeException.class, () -> hashItems("address[]", "[\"10\"]"));
        assertThrows(RuntimeException.class, () -> hashItems("address", "\"10\""));
        // Valid 160-bit prefixed hex, unprefixed 40-char hex (including digit-only), and BigInteger values succeed
        assertEquals(
                hashItems("address[]", "[\"0x1a2f80341409639ea6a35bbcab8299066109aa55\"]"),
                hashItems("address[]", "[\"1a2f80341409639ea6a35bbcab8299066109aa55\"]"));
        assertEquals(
                hashItems("address[]", "[\"0x0000000000000000000000000000000000000010\"]"),
                hashItems("address[]", "[\"0000000000000000000000000000000000000010\"]"));
        assertEquals(
                hashItems("address", "\"0x10\""),
                hashItems("address", "\"0000000000000000000000000000000000000010\""));
        hashItems("address[]", "[\"0x1a2f80341409639ea6a35bbcab8299066109aa55\",\"0x0\"]");

        // BigInteger and small integral JSON numbers work identically in scalar address and address[]
        assertEquals(hashItems("address", "\"0x0\""), hashItems("address", "0"));
        assertEquals(hashItems("address", "\"0x10\""), hashItems("address", "16"));
        assertEquals(hashItems("address[]", "[\"0x0\",\"0x10\"]"), hashItems("address[]", "[0,16]"));
        assertThrows(RuntimeException.class, () -> hashItems("address", "-1"));
        assertThrows(RuntimeException.class, () -> hashItems("address[]", "[-1]"));
        String maxAddr = BigInteger.ONE.shiftLeft(160).subtract(BigInteger.ONE).toString();
        String twoTo160 = BigInteger.ONE.shiftLeft(160).toString();
        hashItems("address[]", "[" + maxAddr + "]");
        assertThrows(RuntimeException.class, () -> hashItems("address[]", "[" + twoTo160 + "]"));
    }

    @Test
    public void testUnpairedSurrogatesRejectedInStrings() {
        assertThrows(RuntimeException.class, () -> hashItems("string", "\"\\uD800\""));
        assertThrows(RuntimeException.class, () -> hashItems("string[]", "[\"\\uDC00\"]"));
    }

    @Test
    public void testExcessiveArrayDimensionsRejectedInSchemaEvenIfUnused() {
        String tooManyDims = "uint8" + repeat("[]", 5000);
        String json = "{\"types\":{\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"}],"
                + "\"Unused\":[{\"name\":\"x\",\"type\":\"" + tooManyDims + "\"}],"
                + "\"Msg\":[{\"name\":\"a\",\"type\":\"uint256\"}]},"
                + "\"primaryType\":\"Msg\",\"domain\":{\"name\":\"demo\"},\"message\":{\"a\":1}}";
        assertThrows(RuntimeException.class, () -> new StructuredDataEncoder(json));
    }

    @Test
    public void testNullMessageRejectedEvenForEmptyPrimaryStruct() throws IOException {
        String missingMsg = "{\"types\":{\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"}],\"Msg\":[]},"
                + "\"primaryType\":\"Msg\",\"domain\":{\"name\":\"demo\"}}";
        StructuredDataEncoder encoder = new StructuredDataEncoder(missingMsg);
        assertThrows(RuntimeException.class, encoder::hashStructuredData);
        assertThrows(RuntimeException.class, () -> encoder.encodeData("Msg", null));
    }

    @Test
    public void testHugeBigIntegerRejectedQuicklyWithoutDecimalFormatting() throws IOException {
        String json = "{\"types\":{\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"}],"
                + "\"Msg\":[{\"name\":\"n\",\"type\":\"uint256\"}]},"
                + "\"primaryType\":\"Msg\",\"domain\":{\"name\":\"demo\"},\"message\":{\"n\":1}}";
        StructuredDataEncoder encoder = new StructuredDataEncoder(json);
        HashMap<String, Object> msg = new HashMap<>();
        msg.put("n", BigInteger.ONE.shiftLeft(1_000_000));
        assertTimeoutPreemptively(Duration.ofSeconds(2),
                () -> assertThrows(RuntimeException.class, () -> encoder.encodeData("Msg", msg)));
    }

    @Test
    public void testReservedPrimitiveStructNamesRejected() {
        assertThrows(RuntimeException.class, () -> hashMsg(
                "\"string\":[{\"name\":\"v\",\"type\":\"uint256\"}],\"Msg\":[{\"name\":\"a\",\"type\":\"string\"},{\"name\":\"b\",\"type\":\"string[]\"}]",
                "{\"a\":\"hi\",\"b\":[]}"));
        assertThrows(RuntimeException.class, () -> hashMsg(
                "\"bytes\":[{\"name\":\"v\",\"type\":\"uint256\"}],\"Msg\":[{\"name\":\"a\",\"type\":\"bytes\"}]",
                "{\"a\":\"0x01\"}"));
        assertThrows(RuntimeException.class, () -> hashMsg(
                "\"uint256\":[{\"name\":\"v\",\"type\":\"uint256\"}],\"Msg\":[{\"name\":\"a\",\"type\":\"uint256\"}]",
                "{\"a\":1}"));
    }

    @Test
    public void testOverflowingFixedArrayDimensionRejectedInSchema() {
        assertThrows(RuntimeException.class, () -> hashMsg(
                "\"Msg\":[{\"name\":\"items\",\"type\":\"uint8[2147483648]\"}]",
                "{}"));
    }

    @Test
    public void testDomainValidationAndEmptyDomainType() throws IOException {
        // Missing CIP23Domain type
        String missingDomainType = "{\"types\":{\"Msg\":[{\"name\":\"x\",\"type\":\"uint256\"}]},"
                + "\"primaryType\":\"Msg\",\"domain\":{},\"message\":{\"x\":1}}";
        RuntimeException e1 = assertThrows(RuntimeException.class, () -> new StructuredDataEncoder(missingDomainType));
        assertEquals("CIP23Domain type is not defined in types", e1.getMessage());

        // Missing domain object
        String missingDomainObj = "{\"types\":{\"CIP23Domain\":[],\"Msg\":[{\"name\":\"x\",\"type\":\"uint256\"}]},"
                + "\"primaryType\":\"Msg\",\"message\":{\"x\":1}}";
        RuntimeException e2 = assertThrows(RuntimeException.class, () -> new StructuredDataEncoder(missingDomainObj));
        assertEquals("Domain object is missing", e2.getMessage());

        // Empty CIP23Domain declaration with empty domain object is valid
        String emptyDomain = "{\"types\":{\"CIP23Domain\":[],\"Msg\":[{\"name\":\"x\",\"type\":\"uint256\"}]},"
                + "\"primaryType\":\"Msg\",\"domain\":{},\"message\":{\"x\":1}}";
        assertEquals(32, new StructuredDataEncoder(emptyDomain).hashStructuredData().length);
    }

    @Test
    public void testEncodedWordBudgetPreventsZeroFillAmplification() {
        String fields = repeat("{\"name\":\"f\",\"type\":\"uint8\"},", 4999) + "{\"name\":\"g\",\"type\":\"uint8\"}";
        String types = "\"Msg\":[{\"name\":\"items\",\"type\":\"Big[]\"}],\"Big\":[" + fields + "]";
        String message = "{\"items\":[" + repeat("{},", 999) + "{}]}";
        assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> assertThrows(RuntimeException.class, () -> hashMsg(types, message)));
    }

    @Test
    public void testDeepRecursiveStructRejectedWithoutStackOverflow() throws IOException {
        String json = "{"
                + "\"types\":{"
                + "\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"}],"
                + "\"Node\":[{\"name\":\"next\",\"type\":\"Node\"}]"
                + "},"
                + "\"primaryType\":\"Node\","
                + "\"domain\":{\"name\":\"demo\"},"
                + "\"message\":{}"
                + "}";
        StructuredDataEncoder encoder = new StructuredDataEncoder(json);
        HashMap<String, Object> root = new HashMap<>();
        HashMap<String, Object> cur = root;
        for (int i = 0; i < 300; i++) {
            HashMap<String, Object> next = new HashMap<>();
            cur.put("next", next);
            cur = next;
        }
        assertThrows(RuntimeException.class, () -> encoder.encodeData("Node", root));
    }

    @Test
    public void testOversizedScalarFixedBytesRejectedEarly() throws IOException {
        String fields = repeat("{\"name\":\"x\",\"type\":\"bytes32\"},", 999) + "{\"name\":\"x\",\"type\":\"bytes32\"}";
        String json = "{"
                + "\"types\":{"
                + "\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"}],"
                + "\"Msg\":[" + fields + "]"
                + "},"
                + "\"primaryType\":\"Msg\","
                + "\"domain\":{\"name\":\"demo\"},"
                + "\"message\":{}"
                + "}";
        StructuredDataEncoder encoder = new StructuredDataEncoder(json);
        HashMap<String, Object> msg = new HashMap<>();
        msg.put("x", "0x" + repeat("aa", 100_000));
        assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> assertThrows(RuntimeException.class, () -> encoder.encodeData("Msg", msg)));
    }

    @Test
    public void testLinkedListAndManyEmptyHighDimArraysEncodeLinearly() throws IOException {
        String json = "{"
                + "\"types\":{"
                + "\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"}],"
                + "\"Msg\":[{\"name\":\"nums\",\"type\":\"uint256[]\"}]"
                + "},"
                + "\"primaryType\":\"Msg\","
                + "\"domain\":{\"name\":\"demo\"},"
                + "\"message\":{\"nums\":[]}"
                + "}";
        StructuredDataEncoder encoder = new StructuredDataEncoder(json);
        LinkedList<Object> nums = new LinkedList<>();
        for (int i = 0; i < 20_000; i++) {
            nums.add(i);
        }
        HashMap<String, Object> msg = new HashMap<>();
        msg.put("nums", nums);
        assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> assertEquals(64, encoder.encodeData("Msg", msg).length));
    }

    @Test
    public void testDynamicInputBudgetPreventsDuplicateStringAmplification() throws IOException {
        String fields = repeat("{\"name\":\"s\",\"type\":\"string\"},", 999) + "{\"name\":\"s\",\"type\":\"string\"}";
        String json = "{"
                + "\"types\":{"
                + "\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"}],"
                + "\"Msg\":[" + fields + "]"
                + "},"
                + "\"primaryType\":\"Msg\","
                + "\"domain\":{\"name\":\"demo\"},"
                + "\"message\":{}"
                + "}";
        StructuredDataEncoder encoder = new StructuredDataEncoder(json);
        HashMap<String, Object> msg = new HashMap<>();
        msg.put("s", repeat("a", 100_000));
        assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> assertThrows(RuntimeException.class, () -> encoder.encodeData("Msg", msg)));
    }

    @Test
    public void testHugeDecimalAddressRejectedQuickly() throws IOException {
        String json = "{"
                + "\"types\":{"
                + "\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"}],"
                + "\"Msg\":[{\"name\":\"addrs\",\"type\":\"address[]\"}]"
                + "},"
                + "\"primaryType\":\"Msg\","
                + "\"domain\":{\"name\":\"demo\"},"
                + "\"message\":{\"addrs\":[]}"
                + "}";
        StructuredDataEncoder encoder = new StructuredDataEncoder(json);
        HashMap<String, Object> msg = new HashMap<>();
        msg.put("addrs", Collections.singletonList("1" + repeat("0", 500_000)));
        assertTimeoutPreemptively(Duration.ofSeconds(2),
                () -> assertThrows(RuntimeException.class, () -> encoder.encodeData("Msg", msg)));
    }

    @Test
    public void testZeroPaddedIntegerAndScalarAddressBudget() throws IOException {
        String intFields = repeat("{\"name\":\"x\",\"type\":\"uint256\"},", 999) + "{\"name\":\"x\",\"type\":\"uint256\"}";
        String intJson = "{\"types\":{\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"}],\"Msg\":[" + intFields + "]},"
                + "\"primaryType\":\"Msg\",\"domain\":{\"name\":\"demo\"},\"message\":{}}";
        StructuredDataEncoder intEncoder = new StructuredDataEncoder(intJson);
        HashMap<String, Object> intMsg = new HashMap<>();
        intMsg.put("x", repeat("0", 100_000) + "1");
        assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> assertThrows(RuntimeException.class, () -> intEncoder.encodeData("Msg", intMsg)));

        String addrFields = repeat("{\"name\":\"a\",\"type\":\"address\"},", 999) + "{\"name\":\"a\",\"type\":\"address\"}";
        String addrJson = "{\"types\":{\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"}],\"Msg\":[" + addrFields + "]},"
                + "\"primaryType\":\"Msg\",\"domain\":{\"name\":\"demo\"},\"message\":{}}";
        StructuredDataEncoder addrEncoder = new StructuredDataEncoder(addrJson);
        HashMap<String, Object> addrMsg = new HashMap<>();
        addrMsg.put("a", "0x" + repeat("0", 100_000) + "1");
        assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> assertThrows(RuntimeException.class, () -> addrEncoder.encodeData("Msg", addrMsg)));
    }

    @Test
    public void testDeeplyNestedListRejectedInBoolArrayWithoutStackOverflow() throws IOException {
        String json = "{\"types\":{\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"}],"
                + "\"Msg\":[{\"name\":\"flags\",\"type\":\"bool[]\"}]},"
                + "\"primaryType\":\"Msg\",\"domain\":{\"name\":\"demo\"},\"message\":{\"flags\":[]}}";
        StructuredDataEncoder encoder = new StructuredDataEncoder(json);
        Object nested = true;
        for (int i = 0; i < 10_000; i++) {
            nested = Collections.singletonList(nested);
        }
        HashMap<String, Object> msg = new HashMap<>();
        msg.put("flags", Collections.singletonList(nested));
        assertThrows(RuntimeException.class, () -> encoder.encodeData("Msg", msg));
    }

    @Test
    public void testManyArrayDimensionsDoNotOverflowStack() throws IOException {
        int depth = 3000;
        String manyDims = "uint8" + repeat("[]", depth);
        String json = "{"
                + "\"types\":{"
                + "\"CIP23Domain\":[{\"name\":\"name\",\"type\":\"string\"},{\"name\":\"version\",\"type\":\"string\"}],"
                + "\"Msg\":[{\"name\":\"items\",\"type\":\"" + manyDims + "\"}]"
                + "},"
                + "\"primaryType\":\"Msg\","
                + "\"domain\":{\"name\":\"demo\",\"version\":\"1\"},"
                + "\"message\":{\"items\":[]}"
                + "}";
        StructuredDataEncoder encoder = new StructuredDataEncoder(json);
        assertEquals(depth, encoder.getArrayDimensionsFromDeclaration(manyDims).size());
        encoder.hashStructuredData();

        // Populate all 3,000 nested list levels directly to verify iterative traversal
        Object nested = 42;
        for (int i = 0; i < depth; i++) {
            nested = Collections.singletonList(nested);
        }
        HashMap<String, Object> msg = new HashMap<>();
        msg.put("items", nested);
        assertEquals(64, encoder.encodeData("Msg", msg).length);
    }

    @Test
    public void testSchemaMutationAfterConstructionDoesNotAffectHashing() throws IOException {
        StructuredDataEncoder encoder = new StructuredDataEncoder(jsonMessageString);
        byte[] before = encoder.hashStructuredData();

        // Mutate backing types map and field list after first hash
        encoder.jsonMessageObject.getTypes().get("Mail").add(new StructuredData.Entry("extra", "uint256"));
        encoder.jsonMessageObject.getTypes().get("Person").clear();

        byte[] after = encoder.hashStructuredData();
        assertEquals(Numeric.toHexString(before), Numeric.toHexString(after));
    }

}
