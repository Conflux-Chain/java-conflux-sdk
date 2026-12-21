package conflux.web3j.crypto;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.bouncycastle.jcajce.provider.digest.Keccak;
import org.web3j.abi.TypeEncoder;
import org.web3j.abi.datatypes.AbiTypes;
import org.web3j.abi.datatypes.Type;
import org.web3j.crypto.Pair;
import org.web3j.utils.Numeric;

import static org.web3j.abi.datatypes.Type.MAX_BYTE_LENGTH;
import static org.web3j.crypto.Hash.sha3;

public class StructuredDataEncoder {
        public final StructuredData.CIP23Message jsonMessageObject;

        private static final Pattern BYTES_TYPE_PATTERN = Pattern.compile("^bytes\\d+$");
        private static final Pattern INTEGER_TYPE_PATTERN = Pattern.compile("^(u?)int(\\d*)$");
        private static final int MAX_ENCODED_WORDS = 2_000_000;
        private static final long MAX_DYNAMIC_INPUT_BYTES = 16L * 1024 * 1024;
        private static final int MAX_STRUCT_DEPTH = 256;
        private static final int MAX_ARRAY_DEPTH = 4096;
        private static final byte[] ZERO_WORD = new byte[MAX_BYTE_LENGTH];
        private static final byte[] EMPTY_SHA3 = sha3(new byte[0]);

        private static final class EncodeBudget {
            int remainingWords = MAX_ENCODED_WORDS;
            long remainingInputBytes = MAX_DYNAMIC_INPUT_BYTES;
            final Set<String> chargedTypes = new HashSet<>();
            private CharsetEncoder utf8Encoder;
            private ByteBuffer utf8Buffer;

            void consumeWords(int count) {
                if (count > remainingWords) {
                    throw new RuntimeException("Structured data exceeds maximum encoded size");
                }
                remainingWords -= count;
            }

            void consumeInputBytes(long count) {
                if (count > remainingInputBytes) {
                    throw new RuntimeException("Structured data exceeds maximum dynamic input size");
                }
                remainingInputBytes -= count;
            }

            CharsetEncoder getUtf8Encoder() {
                if (utf8Encoder == null) {
                    utf8Encoder =
                            StandardCharsets.UTF_8
                                    .newEncoder()
                                    .onMalformedInput(CodingErrorAction.REPORT)
                                    .onUnmappableCharacter(CodingErrorAction.REPORT);
                } else {
                    utf8Encoder.reset();
                }
                return utf8Encoder;
            }

            ByteBuffer getUtf8Buffer() {
                if (utf8Buffer == null) {
                    utf8Buffer = ByteBuffer.allocate(8192);
                } else {
                    utf8Buffer.clear();
                }
                return utf8Buffer;
            }
        }

        private static final class CachedTypeHash {
            final byte[] hash;
            final long encodedTypeLength;

            CachedTypeHash(byte[] hash, long encodedTypeLength) {
                this.hash = hash;
                this.encodedTypeLength = encodedTypeLength;
            }
        }

        private static final class CompiledStruct {
            final String name;
            final List<CompiledField> fields;
            final int encodedLength;

            CompiledStruct(String name, List<CompiledField> fields, int encodedLength) {
                this.name = name;
                this.fields = fields;
                this.encodedLength = encodedLength;
            }
        }

        private static final class CompiledField {
            final String name;
            final String type;
            final boolean isArray;
            final String arrayBaseType;
            final int[] arrayDimensions;
            final int fixedBytesLength;
            CompiledStruct structTarget;

            CompiledField(StructuredData.Entry entry) {
                this.name = entry.getName();
                this.type = entry.getType();
                int bracketPos = this.type.indexOf('[');
                if (bracketPos >= 0) {
                    this.isArray = true;
                    this.arrayBaseType = this.type.substring(0, bracketPos);
                    this.arrayDimensions = parseArrayDimensionsArray(this.type, bracketPos);
                    this.fixedBytesLength = -1;
                } else {
                    this.isArray = false;
                    this.arrayBaseType = null;
                    this.arrayDimensions = null;
                    this.fixedBytesLength =
                            BYTES_TYPE_PATTERN.matcher(this.type).matches()
                                    ? parseFixedBytesLength(this.type)
                                    : -1;
                }
            }
        }

        // The types are fixed once the message is parsed, so each type hash is computed only once
        private final Map<String, List<StructuredData.Entry>> typesSnapshot;
        private final Map<String, CompiledStruct> compiledTypes;
        private final Map<String, CachedTypeHash> typeHashes = new ConcurrentHashMap<>();

        public StructuredDataEncoder(String jsonMessageInString) throws IOException, RuntimeException {
            // Parse String Message into object and validate
            this.jsonMessageObject = parseJSONMessage(jsonMessageInString);
            this.typesSnapshot = snapshotTypes(this.jsonMessageObject.getTypes());
            this.compiledTypes = compileTypes(this.typesSnapshot);
        }

        private static Map<String, List<StructuredData.Entry>> snapshotTypes(
                Map<String, List<StructuredData.Entry>> types) {
            Map<String, List<StructuredData.Entry>> copy = new HashMap<>(types.size());
            for (Map.Entry<String, List<StructuredData.Entry>> entry : types.entrySet()) {
                copy.put(entry.getKey(), Collections.unmodifiableList(new ArrayList<>(entry.getValue())));
            }
            return Collections.unmodifiableMap(copy);
        }

        private static Map<String, CompiledStruct> compileTypes(
                Map<String, List<StructuredData.Entry>> types) {
            Map<String, CompiledStruct> compiled = new HashMap<>(types.size());
            for (Map.Entry<String, List<StructuredData.Entry>> entry : types.entrySet()) {
                String structName = entry.getKey();
                List<StructuredData.Entry> rawFields = entry.getValue();
                List<CompiledField> fields = new ArrayList<>(rawFields.size());
                int len = structName.length() + 2; // name + "(" + ")"
                for (int i = 0; i < rawFields.size(); i++) {
                    StructuredData.Entry rawField = rawFields.get(i);
                    fields.add(new CompiledField(rawField));
                    len += rawField.getType().length() + 1 + rawField.getName().length();
                    if (i > 0) {
                        len += 1; // ","
                    }
                }
                compiled.put(
                        structName,
                        new CompiledStruct(structName, Collections.unmodifiableList(fields), len));
            }
            // Resolve struct references once so encoding never rescans type names or map keys
            for (CompiledStruct struct : compiled.values()) {
                for (CompiledField field : struct.fields) {
                    String baseType = field.isArray ? field.arrayBaseType : field.type;
                    field.structTarget = compiled.get(baseType);
                }
            }
            return Collections.unmodifiableMap(compiled);
        }

        private static int[] parseArrayDimensionsArray(String declaration, int bracketStart) {
            int count = 0;
            for (int i = bracketStart; i < declaration.length(); i++) {
                if (declaration.charAt(i) == '[') {
                    count++;
                }
            }
            int[] dims = new int[count];
            int idx = 0;
            int i = bracketStart;
            while (i < declaration.length()) {
                int close = declaration.indexOf(']', i + 1);
                dims[idx++] =
                        (close == i + 1) ? -1 : Integer.parseInt(declaration.substring(i + 1, close));
                i = close + 1;
            }
            return dims;
        }

        private static boolean isValidIdentifier(String s) {
            if (s == null || s.isEmpty()) {
                return false;
            }
            char first = s.charAt(0);
            if (!((first >= 'a' && first <= 'z')
                    || (first >= 'A' && first <= 'Z')
                    || first == '_'
                    || first == '$')) {
                return false;
            }
            for (int i = 1; i < s.length(); i++) {
                char c = s.charAt(i);
                if (!((c >= 'a' && c <= 'z')
                        || (c >= 'A' && c <= 'Z')
                        || (c >= '0' && c <= '9')
                        || c == '_'
                        || c == '$')) {
                    return false;
                }
            }
            return true;
        }

        private static boolean hasValidArraySuffix(String type, int bracketStart) {
            int len = type.length();
            if (bracketStart < 0 || bracketStart >= len) {
                return false;
            }
            int dims = 0;
            int i = bracketStart;
            while (i < len) {
                if (type.charAt(i) != '[' || ++dims > MAX_ARRAY_DEPTH) {
                    return false;
                }
                i++;
                if (i < len && type.charAt(i) != ']') {
                    char firstDigit = type.charAt(i);
                    if (firstDigit < '1' || firstDigit > '9') {
                        return false;
                    }
                    long dim = firstDigit - '0';
                    i++;
                    while (i < len && type.charAt(i) >= '0' && type.charAt(i) <= '9') {
                        dim = dim * 10 + (type.charAt(i) - '0');
                        if (dim > Integer.MAX_VALUE) {
                            return false;
                        }
                        i++;
                    }
                }
                if (i >= len || type.charAt(i) != ']') {
                    return false;
                }
                i++;
            }
            return true;
        }

        private static boolean isValidType(String type) {
            if (type == null || type.isEmpty()) {
                return false;
            }
            int bracketPos = type.indexOf('[');
            if (bracketPos < 0) {
                return isValidIdentifier(type);
            }
            return isValidIdentifier(type.substring(0, bracketPos))
                    && hasValidArraySuffix(type, bracketPos);
        }

        private static boolean isArrayType(String type) {
            if (type == null || type.isEmpty()) {
                return false;
            }
            int bracketPos = type.indexOf('[');
            return bracketPos > 0
                    && isValidIdentifier(type.substring(0, bracketPos))
                    && hasValidArraySuffix(type, bracketPos);
        }

        public Set<String> getDependencies(String primaryType) {
            return getDependencies(primaryType, null);
        }

        private Set<String> getDependencies(String primaryType, EncodeBudget budget) {
            // Find all the dependencies of a type
            CompiledStruct root = compiledTypes.get(primaryType);
            Set<String> deps = new HashSet<>();

            if (root == null) {
                return deps;
            }

            List<CompiledStruct> remainingTypes = new ArrayList<>();
            remainingTypes.add(root);
            deps.add(root.name);
            if (budget != null) {
                budget.consumeInputBytes(root.encodedLength);
            }

            while (remainingTypes.size() > 0) {
                CompiledStruct struct = remainingTypes.remove(remainingTypes.size() - 1);

                for (CompiledField field : struct.fields) {
                    CompiledStruct target = field.structTarget;
                    if (target != null && deps.add(target.name)) {
                        if (budget != null) {
                            budget.consumeInputBytes(target.encodedLength);
                        }
                        remainingTypes.add(target);
                    }
                }
            }

            return deps;
        }

        public String encodeStruct(String structName) {
            Map<String, List<StructuredData.Entry>> types = typesSnapshot;

            return types.get(structName).stream()
                    .map(entry -> entry.getType() + " " + entry.getName())
                    .collect(Collectors.joining(",", structName + "(", ")"));
        }

        public String encodeType(String primaryType) {
            return encodeType(primaryType, null);
        }

        private String encodeType(String primaryType, EncodeBudget budget) {
            Set<String> deps = getDependencies(primaryType, budget);
            deps.remove(primaryType);

            // Sort the other dependencies based on Alphabetical Order and finally add the primaryType
            List<String> depsAsList = new ArrayList<>(deps);
            Collections.sort(depsAsList);
            depsAsList.add(0, primaryType);

            StringBuilder result = new StringBuilder();
            for (String structName : depsAsList) {
                result.append(encodeStruct(structName));
            }

            return result.toString();
        }

        public byte[] typeHash(String primaryType) {
            return typeHash(primaryType, null);
        }

        private byte[] typeHash(String primaryType, EncodeBudget budget) {
            CachedTypeHash cached = typeHashes.get(primaryType);
            if (cached != null) {
                if (budget != null && budget.chargedTypes.add(primaryType)) {
                    budget.consumeInputBytes(cached.encodedTypeLength);
                }
                return cached.hash.clone();
            }
            byte[] encodedTypeBytes = encodeType(primaryType, budget).getBytes(StandardCharsets.UTF_8);
            if (budget != null) {
                budget.chargedTypes.add(primaryType);
            }
            CachedTypeHash computed = new CachedTypeHash(sha3(encodedTypeBytes), encodedTypeBytes.length);
            CachedTypeHash existing = typeHashes.putIfAbsent(primaryType, computed);
            return (existing != null ? existing : computed).hash.clone();
        }

        public List<Integer> getArrayDimensionsFromDeclaration(String declaration) {
            // Get the dimensions which were declared in Schema.
            // If any dimension is empty, then it's value is set to -1.
            List<Integer> dimensions = new ArrayList<>();
            if (!isArrayType(declaration)) {
                return dimensions;
            }
            int i = declaration.indexOf('[');
            int len = declaration.length();
            while (i < len) {
                int close = declaration.indexOf(']', i + 1);
                String currentDimension = declaration.substring(i + 1, close);
                if (currentDimension.isEmpty()) {
                    dimensions.add(-1);
                } else {
                    dimensions.add(Integer.parseInt(currentDimension));
                }
                i = close + 1;
            }

            return dimensions;
        }

        @SuppressWarnings("unchecked")
        public List<Pair> getDepthsAndDimensions(Object data, int depth) {
            if (!(data instanceof List)) {
                // Nothing more to recurse, since the data is no more an array
                return new ArrayList<>();
            }

            List<Pair> list = new ArrayList<>();
            List<Object> dataAsArray = (List<Object>) data;
            list.add(new Pair(depth, dataAsArray.size()));
            for (Object subdimensionalData : dataAsArray) {
                list.addAll(getDepthsAndDimensions(subdimensionalData, depth + 1));
            }

            return list;
        }

        public List<Integer> getArrayDimensionsFromData(Object data) throws RuntimeException {
            List<Pair> depthsAndDimensions = getDepthsAndDimensions(data, 0);
            // groupedByDepth has key as depth and value as List(pair(Depth, Dimension))
            Map<Object, List<Pair>> groupedByDepth =
                    depthsAndDimensions.stream().collect(Collectors.groupingBy(Pair::getFirst));

            // depthDimensionsMap is aimed to have key as depth and value as List(Dimension)
            Map<Integer, List<Integer>> depthDimensionsMap = new HashMap<>();
            for (Map.Entry<Object, List<Pair>> entry : groupedByDepth.entrySet()) {
                List<Integer> pureDimensions = new ArrayList<>();
                for (Pair depthDimensionPair : entry.getValue()) {
                    pureDimensions.add((Integer) depthDimensionPair.getSecond());
                }
                depthDimensionsMap.put((Integer) entry.getKey(), pureDimensions);
            }

            List<Integer> dimensions = new ArrayList<>();
            for (Map.Entry<Integer, List<Integer>> entry : depthDimensionsMap.entrySet()) {
                Set<Integer> setOfDimensionsInParticularDepth = new TreeSet<>(entry.getValue());
                if (setOfDimensionsInParticularDepth.size() != 1) {
                    throw new RuntimeException(
                            String.format(
                                    "Depth %d of array data has more than one dimensions",
                                    entry.getKey()));
                }
                dimensions.add(setOfDimensionsInParticularDepth.stream().findFirst().get());
            }

            return dimensions;
        }

        public List<Object> flattenMultidimensionalArray(Object data) {
            if (!(data instanceof List)) {
                return new ArrayList<Object>() {
                    {
                        add(data);
                    }
                };
            }

            List<Object> flattenedArray = new ArrayList<>();
            for (Object arrayItem : (List) data) {
                flattenedArray.addAll(flattenMultidimensionalArray(arrayItem));
            }

            return flattenedArray;
        }

        private int parseIntegerBitWidth(String type) {
            Matcher matcher = INTEGER_TYPE_PATTERN.matcher(type);
            if (!matcher.matches()) {
                throw new RuntimeException("Invalid integer type " + type);
            }
            String widthStr = matcher.group(2);
            if (widthStr.isEmpty()) {
                return 256;
            }
            if (widthStr.startsWith("0") || widthStr.length() > 3) {
                throw new RuntimeException("Invalid integer type " + type);
            }
            int bits = Integer.parseInt(widthStr);
            if (bits < 8 || bits > 256 || bits % 8 != 0) {
                throw new RuntimeException("Invalid integer type " + type);
            }
            return bits;
        }

        private static int parseFixedBytesLength(String type) {
            String lenStr = type.substring(5);
            if (lenStr.startsWith("0") || lenStr.length() > 2) {
                throw new RuntimeException("Invalid bytes type " + type);
            }
            int len = Integer.parseInt(lenStr);
            if (len < 1 || len > MAX_BYTE_LENGTH) {
                throw new RuntimeException("Invalid bytes type " + type);
            }
            return len;
        }

        /** Reject values that do not fit the declared type, e.g. -1 as uint256 would encode as 2^256-1. */
        private void checkIntegerRange(String type, BigInteger value) {
            int bits = parseIntegerBitWidth(type);
            boolean unsigned = type.startsWith("u");
            // bitLength excludes the sign bit
            boolean inRange =
                    unsigned
                            ? value.signum() >= 0 && value.bitLength() <= bits
                            : value.bitLength() <= bits - 1;
            if (!inRange) {
                throw new RuntimeException(
                        "Value with " + value.bitLength() + " bits is out of range for type " + type);
            }
        }

        private static String stripLeadingZeros(String s) {
            int i = 0;
            int len = s.length();
            while (i < len - 1 && s.charAt(i) == '0') {
                i++;
            }
            return i == 0 ? s : s.substring(i);
        }

        private static String describeValueType(Object value) {
            return value == null ? "null" : value.getClass().getName();
        }

        private static byte[] hashUtf8String(String str, EncodeBudget budget) {
            if (str.length() > budget.remainingInputBytes) {
                throw new RuntimeException("Structured data exceeds maximum dynamic input size");
            }
            CharsetEncoder encoder = budget.getUtf8Encoder();
            ByteBuffer out = budget.getUtf8Buffer();
            CharBuffer in = CharBuffer.wrap(str);
            Keccak.Digest256 digest = new Keccak.Digest256();
            while (true) {
                CoderResult cr = encoder.encode(in, out, true);
                if (cr.isMalformed() || cr.isUnmappable()) {
                    throw new IllegalArgumentException("Invalid UTF-16 string");
                }
                out.flip();
                int len = out.remaining();
                if (len > 0) {
                    budget.consumeInputBytes(len);
                    digest.update(out.array(), 0, len);
                }
                out.clear();
                if (cr.isUnderflow()) {
                    break;
                }
            }
            while (true) {
                CoderResult cr = encoder.flush(out);
                if (cr.isMalformed() || cr.isUnmappable()) {
                    throw new IllegalArgumentException("Invalid UTF-16 string");
                }
                out.flip();
                int len = out.remaining();
                if (len > 0) {
                    budget.consumeInputBytes(len);
                    digest.update(out.array(), 0, len);
                }
                out.clear();
                if (cr.isUnderflow()) {
                    break;
                }
            }
            return digest.digest();
        }

        private static boolean isAsciiHexDigit(char c) {
            return (c >= '0' && c <= '9')
                    || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F');
        }

        private static boolean isAsciiHex(String s, int start) {
            int len = s.length();
            if (start >= len) {
                return false;
            }
            for (int i = start; i < len; i++) {
                if (!isAsciiHexDigit(s.charAt(i))) {
                    return false;
                }
            }
            return true;
        }

        private static boolean isAsciiDigits(String s, int start) {
            int len = s.length();
            if (start >= len) {
                return false;
            }
            for (int i = start; i < len; i++) {
                char c = s.charAt(i);
                if (c < '0' || c > '9') {
                    return false;
                }
            }
            return true;
        }

        private static byte[] encodeAddressValue(Object data, EncodeBudget budget) {
            BigInteger bi;
            if (data instanceof BigInteger) {
                bi = (BigInteger) data;
            } else if (data instanceof Byte
                    || data instanceof Short
                    || data instanceof Integer
                    || data instanceof Long) {
                bi = BigInteger.valueOf(((Number) data).longValue());
            } else if (data instanceof String) {
                String str = (String) data;
                budget.consumeInputBytes(str.length());
                if (Numeric.containsHexPrefix(str)) {
                    if (!isAsciiHex(str, 2)) {
                        throw new IllegalArgumentException("Invalid address hex string");
                    }
                    String significant = stripLeadingZeros(str.substring(2));
                    if (significant.length() > 40) {
                        throw new RuntimeException("Address value out of 160-bit range");
                    }
                    bi = new BigInteger(significant, 16);
                } else if (str.length() == 40 && isAsciiHex(str, 0)) {
                    bi = new BigInteger(str, 16);
                } else {
                    throw new IllegalArgumentException("Invalid address value");
                }
            } else {
                throw new RuntimeException("Invalid address value of type: " + describeValueType(data));
            }
            if (bi.signum() < 0 || bi.bitLength() > 160) {
                throw new RuntimeException("Address value out of 160-bit range");
            }
            return Numeric.toBytesPadded(bi, MAX_BYTE_LENGTH);
        }

        private byte[] convertToEncodedItem(String baseType, Object data, EncodeBudget budget) {
            if (baseType.startsWith("uint") || baseType.startsWith("int")) {
                BigInteger value = convertToBigInt(data, budget);
                checkIntegerRange(baseType, value);
                if (value.signum() >= 0) {
                    return Numeric.toBytesPadded(value, MAX_BYTE_LENGTH);
                }
                byte signPadding = (byte) 0xff;
                byte[] rawValue = value.toByteArray();
                byte[] hashBytes = new byte[MAX_BYTE_LENGTH];
                for (int i = 0; i < hashBytes.length; i++) {
                    hashBytes[i] = signPadding;
                }
                System.arraycopy(
                        rawValue,
                        0,
                        hashBytes,
                        MAX_BYTE_LENGTH - rawValue.length,
                        rawValue.length);
                return hashBytes;
            } else if (baseType.equals("bool")) {
                if (!(data instanceof Boolean)) {
                    throw new RuntimeException("Invalid bool value of type: " + describeValueType(data));
                }
                return Numeric.toBytesPadded(
                        ((Boolean) data) ? BigInteger.ONE : BigInteger.ZERO,
                        MAX_BYTE_LENGTH);
            } else if (baseType.equals("string")) {
                if (!(data instanceof String)) {
                    throw new RuntimeException("Invalid string value of type: " + describeValueType(data));
                }
                return hashUtf8String((String) data, budget);
            } else if (baseType.equals("bytes")) {
                if (!(data instanceof String)) {
                    throw new RuntimeException("Invalid bytes value of type: " + describeValueType(data));
                }
                String str = (String) data;
                budget.consumeInputBytes(str.length());
                return sha3(parseHexBytes(str));
            } else if (BYTES_TYPE_PATTERN.matcher(baseType).matches()) {
                if (!(data instanceof String)) {
                    throw new RuntimeException(
                            "Invalid " + baseType + " value of type: " + describeValueType(data));
                }
                int expectedLen = parseFixedBytesLength(baseType);
                byte[] raw = parseFixedHexBytes((String) data, expectedLen);
                byte[] hashBytes = new byte[MAX_BYTE_LENGTH];
                System.arraycopy(raw, 0, hashBytes, 0, raw.length);
                return hashBytes;
            } else if (baseType.equals("address")) {
                return encodeAddressValue(data, budget);
            } else {
                throw new RuntimeException("Unsupported array base type: " + baseType);
            }
        }

        private static final class ArrayFrame {
            final int dimIndex;
            final Iterator<Object> iterator;
            Keccak.Digest256 digest;

            ArrayFrame(int dimIndex, List<Object> items) {
                this.dimIndex = dimIndex;
                this.iterator = items.iterator();
            }

            void update(byte[] bytes) {
                if (digest == null) {
                    digest = new Keccak.Digest256();
                }
                digest.update(bytes, 0, bytes.length);
            }

            byte[] finish() {
                return digest == null ? EMPTY_SHA3 : digest.digest();
            }
        }

        @SuppressWarnings("unchecked")
        private static List<Object> asValidatedArrayList(
                String arrayType, int expectedLength, Object value) {
            if (!(value instanceof List)) {
                throw new RuntimeException(
                        "Invalid " + arrayType + " value of type: " + describeValueType(value));
            }
            List<Object> items = (List<Object>) value;
            if (expectedLength >= 0 && items.size() != expectedLength) {
                throw new RuntimeException(
                        String.format(
                                "Array data for %s has length %d, but expected length is %d",
                                arrayType, items.size(), expectedLength));
            }
            return items;
        }

        /**
         * Encode an array as the keccak256 hash of its concatenated element encodings. The last pair of
         * brackets is the outermost dimension, and every nested array is hashed on its own, so that
         * differently shaped arrays never share an encoding.
         */
        @SuppressWarnings("unchecked")
        private byte[] encodeArray(
                CompiledField field, Object value, EncodeBudget budget, int structDepth) {
            String arrayType = field.type;
            String baseType = field.arrayBaseType;
            CompiledStruct elementStruct = field.structTarget;
            int[] dimensions = field.arrayDimensions;
            int outerDimIndex = dimensions.length - 1;

            List<Object> rootItems = asValidatedArrayList(arrayType, dimensions[outerDimIndex], value);
            budget.consumeWords(rootItems.size());
            Deque<ArrayFrame> stack = new ArrayDeque<>();
            stack.push(new ArrayFrame(outerDimIndex, rootItems));

            while (true) {
                ArrayFrame frame = stack.peek();
                if (!frame.iterator.hasNext()) {
                    stack.pop();
                    byte[] hashed = frame.finish();
                    if (stack.isEmpty()) {
                        return hashed;
                    }
                    stack.peek().update(hashed);
                    continue;
                }

                Object item = frame.iterator.next();
                if (item == null) {
                    throw new RuntimeException("Array element cannot be null for type " + arrayType);
                }

                if (frame.dimIndex > 0) {
                    int childDimIndex = frame.dimIndex - 1;
                    List<Object> childItems =
                            asValidatedArrayList(arrayType, dimensions[childDimIndex], item);
                    budget.consumeWords(childItems.size());
                    stack.push(new ArrayFrame(childDimIndex, childItems));
                } else {
                    byte[] encodedItem;
                    if (elementStruct != null) {
                        if (!(item instanceof HashMap)) {
                            throw new RuntimeException(
                                    "Expected struct object for type "
                                            + elementStruct.name
                                            + ", got "
                                            + describeValueType(item));
                        }
                        encodedItem =
                                sha3(
                                        encodeData(
                                                elementStruct,
                                                (HashMap<String, Object>) item,
                                                budget,
                                                structDepth + 1));
                    } else {
                        encodedItem = convertToEncodedItem(baseType, item, budget);
                    }
                    frame.update(encodedItem);
                }
            }
        }

        public byte[] encodeData(String primaryType, HashMap<String, Object> data)
                throws RuntimeException {
            return encodeData(primaryType, data, new EncodeBudget(), 0);
        }

        private byte[] encodeData(
                String primaryType,
                HashMap<String, Object> data,
                EncodeBudget budget,
                int structDepth)
                throws RuntimeException {
            CompiledStruct struct = compiledTypes.get(primaryType);
            if (struct == null) {
                throw new RuntimeException("Unknown struct type: " + primaryType);
            }
            return encodeData(struct, data, budget, structDepth);
        }

        @SuppressWarnings("unchecked")
        private byte[] encodeData(
                CompiledStruct struct,
                HashMap<String, Object> data,
                EncodeBudget budget,
                int structDepth)
                throws RuntimeException {
            if (data == null) {
                throw new RuntimeException("Struct data cannot be null for type " + struct.name);
            }
            if (structDepth > MAX_STRUCT_DEPTH) {
                throw new RuntimeException("Structured data exceeds maximum struct nesting depth");
            }
            List<CompiledField> fields = struct.fields;
            budget.consumeWords(1 + fields.size());

            List<String> encTypes = new ArrayList<>(1 + fields.size());
            List<Object> encValues = new ArrayList<>(1 + fields.size());

            // Add typehash
            encTypes.add("bytes32");
            encValues.add(typeHash(struct.name, budget));

            // Add field contents
            for (CompiledField field : fields) {
                Object value = data.get(field.name);

                if (value == null) {
                    // A missing field of any type is 32 zero bytes, as in the cip-23 JavaScript library
                    encTypes.add("bytes32");
                    encValues.add(ZERO_WORD);
                    continue;
                }

                if (field.type.equals("string")) {
                    if (!(value instanceof String)) {
                        throw new RuntimeException(
                                "Invalid string value of type: " + describeValueType(value));
                    }
                    encTypes.add("bytes32");
                    encValues.add(hashUtf8String((String) value, budget));
                } else if (field.type.equals("bytes")) {
                    if (!(value instanceof String)) {
                        throw new RuntimeException(
                                "Invalid bytes value of type: " + describeValueType(value));
                    }
                    String str = (String) value;
                    budget.consumeInputBytes(str.length());
                    encTypes.add(("bytes32"));
                    encValues.add(sha3(parseHexBytes(str)));
                } else if (field.type.equals("address")) {
                    encTypes.add("bytes32");
                    encValues.add(encodeAddressValue(value, budget));
                } else if (!field.isArray && field.structTarget != null) {
                    // User Defined Type
                    if (!(value instanceof HashMap)) {
                        throw new RuntimeException(
                                "Expected struct object for type "
                                        + field.structTarget.name
                                        + ", got "
                                        + describeValueType(value));
                    }
                    byte[] hashedValue =
                            sha3(
                                    encodeData(
                                            field.structTarget,
                                            (HashMap<String, Object>) value,
                                            budget,
                                            structDepth + 1));
                    encTypes.add("bytes32");
                    encValues.add(hashedValue);
                } else if (field.fixedBytesLength > 0) {
                    if (!(value instanceof String)) {
                        throw new RuntimeException(
                                "Invalid " + field.type + " value of type: " + describeValueType(value));
                    }
                    encTypes.add(field.type);
                    encValues.add(parseFixedHexBytes((String) value, field.fixedBytesLength));
                } else if (field.isArray) {
                    byte[] hashedValue = encodeArray(field, value, budget, structDepth);
                    encTypes.add("bytes32");
                    encValues.add(hashedValue);
                } else if (field.type.startsWith("uint") || field.type.startsWith("int")) {
                    encTypes.add(field.type);
                    // convert to BigInteger for ABI constructor compatibility
                    try {
                        BigInteger integer = convertToBigInt(value, budget);
                        checkIntegerRange(field.type, integer);
                        encValues.add(integer);
                    } catch (NumberFormatException | NullPointerException e) {
                        encValues.add(
                                value); // value null or failed to convert, fallback to add string as
                        // before
                    }
                } else {
                    encTypes.add(field.type);
                    encValues.add(value);
                }
            }

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            for (int i = 0; i < encTypes.size(); i++) {
                if (encTypes.get(i).equals("bytes32")
                        && encValues.get(i) instanceof byte[]
                        && ((byte[]) encValues.get(i)).length == MAX_BYTE_LENGTH) {
                    // Already a full word, no need to look up an ABI class by reflection
                    baos.write((byte[]) encValues.get(i), 0, MAX_BYTE_LENGTH);
                    continue;
                }

                Class<Type> typeClazz = (Class<Type>) AbiTypes.getType(encTypes.get(i));

                boolean atleastOneConstructorExistsForGivenParametersType = false;
                // Using the Reflection API to get the types of the parameters
                Constructor[] constructors = typeClazz.getConstructors();
                for (Constructor constructor : constructors) {
                    // Check which constructor matches
                    try {
                        Class[] parameterTypes = constructor.getParameterTypes();
                        byte[] temp =
                                Numeric.hexStringToByteArray(
                                        TypeEncoder.encode(
                                                typeClazz
                                                        .getDeclaredConstructor(parameterTypes)
                                                        .newInstance(encValues.get(i))));
                        baos.write(temp, 0, temp.length);
                        atleastOneConstructorExistsForGivenParametersType = true;
                        break;
                    } catch (IllegalArgumentException
                             | NoSuchMethodException
                             | InstantiationException
                             | IllegalAccessException
                             | InvocationTargetException ignored) {
                    }
                }

                if (!atleastOneConstructorExistsForGivenParametersType) {
                    throw new RuntimeException(
                            String.format(
                                    "Received an invalid argument for which no constructor"
                                            + " exists for the ABI Class %s",
                                    typeClazz.getSimpleName()));
                }
            }

            return baos.toByteArray();
        }

        private BigInteger convertToBigInt(Object value, EncodeBudget budget)
                throws NumberFormatException, NullPointerException {
            if (value instanceof BigInteger) {
                return (BigInteger) value;
            }
            if (value instanceof Byte
                    || value instanceof Short
                    || value instanceof Integer
                    || value instanceof Long) {
                return BigInteger.valueOf(((Number) value).longValue());
            }
            if (!(value instanceof String)) {
                throw new RuntimeException("Invalid integer value of type: " + describeValueType(value));
            }
            String str = (String) value;
            budget.consumeInputBytes(str.length());
            if (str.startsWith("0x")) {
                if (!isAsciiHex(str, 2)) {
                    throw new NumberFormatException("Invalid hex integer");
                }
                String significant = stripLeadingZeros(str.substring(2));
                if (significant.length() > 64) {
                    throw new RuntimeException("Value is out of 256-bit range");
                }
                return new BigInteger(significant, 16);
            } else {
                boolean negative = str.startsWith("-");
                int start = negative ? 1 : 0;
                if (!isAsciiDigits(str, start)) {
                    throw new NumberFormatException("Invalid decimal integer");
                }
                String significant = stripLeadingZeros(negative ? str.substring(1) : str);
                if (significant.length() > 78) {
                    throw new RuntimeException("Value is out of 256-bit range");
                }
                return new BigInteger(negative ? "-" + significant : significant);
            }
        }

        public byte[] hashMessage(String primaryType, HashMap<String, Object> data)
                throws RuntimeException {
            return sha3(encodeData(primaryType, data));
        }

        public byte[] hashDomain() throws RuntimeException {
            return hashDomain(new EncodeBudget());
        }

        @SuppressWarnings("unchecked")
        private byte[] hashDomain(EncodeBudget budget) throws RuntimeException {
            if (!typesSnapshot.containsKey("CIP23Domain")) {
                throw new RuntimeException("CIP23Domain type is not defined in types");
            }
            if (jsonMessageObject.getDomain() == null) {
                throw new RuntimeException("Domain object is missing");
            }
            ObjectMapper oMapper = new ObjectMapper();
            HashMap<String, Object> data =
                    oMapper.convertValue(jsonMessageObject.getDomain(), HashMap.class);

            if (data.get("chainId") != null) {
                data.put("chainId", ((HashMap<String, Object>) data.get("chainId")).get("value"));
            } else {
                data.remove("chainId");
            }

            if (data.get("verifyingContract") != null) {
                data.put(
                        "verifyingContract",
                        ((HashMap<String, Object>) data.get("verifyingContract")).get("value"));
            } else {
                data.remove("verifyingContract");
            }

            if (data.get("salt") == null) {
                data.remove("salt");
            }
            return sha3(encodeData("CIP23Domain", data, budget, 0));
        }

        private static boolean isReservedPrimitiveType(String name) {
            return name.equals("address")
                    || name.equals("bool")
                    || name.equals("string")
                    || name.equals("bytes")
                    || INTEGER_TYPE_PATTERN.matcher(name).matches()
                    || BYTES_TYPE_PATTERN.matcher(name).matches();
        }

        public void validateStructuredData(StructuredData.CIP23Message jsonMessageObject)
                throws RuntimeException {
            HashMap<String, List<StructuredData.Entry>> types = jsonMessageObject.getTypes();
            String primaryType = jsonMessageObject.getPrimaryType();
            if (primaryType == null || types == null || !types.containsKey(primaryType)) {
                throw new RuntimeException(
                        String.format("Primary type %s is not defined in types", primaryType));
            }
            if (!types.containsKey("CIP23Domain")) {
                throw new RuntimeException("CIP23Domain type is not defined in types");
            }
            if (jsonMessageObject.getDomain() == null) {
                throw new RuntimeException("Domain object is missing");
            }
            long totalSchemaChars = 0;
            int totalFields = 0;
            for (String structName : types.keySet()) {
                // Struct names are part of the hashed type string, so anything but a plain identifier
                // could imitate the type string of another struct, and primitive names cannot be shadowed
                if (!isValidIdentifier(structName) || isReservedPrimitiveType(structName)) {
                    throw new RuntimeException(String.format("Invalid Struct Name %s", structName));
                }
                totalSchemaChars += structName.length() + 2L;
                if (totalSchemaChars > MAX_DYNAMIC_INPUT_BYTES) {
                    throw new RuntimeException("Structured data schema exceeds maximum size");
                }
                List<StructuredData.Entry> fields = types.get(structName);
                if (fields == null) {
                    throw new RuntimeException(String.format("Fields list is null for %s", structName));
                }
                if (fields.size() > MAX_ENCODED_WORDS - totalFields) {
                    throw new RuntimeException("Structured data schema exceeds maximum field count");
                }
                totalFields += fields.size();
                for (StructuredData.Entry entry : fields) {
                    if (entry == null || !isValidIdentifier(entry.getName())) {
                        // raise Error
                        throw new RuntimeException(
                                String.format(
                                        "Invalid Identifier %s in %s",
                                        entry == null ? "null" : entry.getName(),
                                        structName));
                    }
                    if (!isValidType(entry.getType())) {
                        // raise Error
                        throw new RuntimeException(
                                String.format("Invalid Type %s in %s", entry.getType(), structName));
                    }
                    totalSchemaChars += entry.getType().length() + entry.getName().length() + 2L;
                    if (totalSchemaChars > MAX_DYNAMIC_INPUT_BYTES) {
                        throw new RuntimeException("Structured data schema exceeds maximum size");
                    }
                    String fieldType = entry.getType();
                    int bracketPos = fieldType.indexOf('[');
                    String baseType = bracketPos >= 0 ? fieldType.substring(0, bracketPos) : fieldType;
                    if (!types.containsKey(baseType)) {
                        if (baseType.equals("address")
                                || baseType.equals("bool")
                                || baseType.equals("string")
                                || baseType.equals("bytes")) {
                            // supported primitive type
                        } else if (INTEGER_TYPE_PATTERN.matcher(baseType).matches()) {
                            parseIntegerBitWidth(baseType);
                        } else if (BYTES_TYPE_PATTERN.matcher(baseType).matches()) {
                            parseFixedBytesLength(baseType);
                        } else {
                            throw new RuntimeException(
                                    String.format("Invalid Type %s in %s", entry.getType(), structName));
                        }
                    }
                }
            }
        }

        public StructuredData.CIP23Message parseJSONMessage(String jsonMessageInString)
                throws IOException, RuntimeException {
            ObjectMapper mapper = new ObjectMapper();

            // convert JSON string to EIP712Message object
            StructuredData.CIP23Message tempJSONMessageObject =
                    mapper.readValue(jsonMessageInString, StructuredData.CIP23Message.class);
            validateStructuredData(tempJSONMessageObject);

            return tempJSONMessageObject;
        }

        @SuppressWarnings("unchecked")
        public byte[] getStructuredData() throws RuntimeException {

            ByteArrayOutputStream baos = new ByteArrayOutputStream();

            final String messagePrefix = "\u0019\u0001";
            byte[] prefix = messagePrefix.getBytes();
            baos.write(prefix, 0, prefix.length);

            EncodeBudget budget = new EncodeBudget();
            byte[] domainHash = hashDomain(budget);
            baos.write(domainHash, 0, domainHash.length);

            Object message = jsonMessageObject.getMessage();
            if (!(message instanceof HashMap)) {
                throw new RuntimeException(
                        "Message must be a struct object, got " + describeValueType(message));
            }
            byte[] dataHash =
                    sha3(
                            encodeData(
                                    jsonMessageObject.getPrimaryType(),
                                    (HashMap<String, Object>) message,
                                    budget,
                                    0));
            baos.write(dataHash, 0, dataHash.length);

            return baos.toByteArray();
        }

        @SuppressWarnings("unchecked")
        public byte[] hashStructuredData() throws RuntimeException {
            return sha3(getStructuredData());
        }

        private static byte[] parseHexBytes(String inputValue) {
            if (inputValue == null) {
                throw new IllegalArgumentException("Input value cannot be null");
            }
            int prefixLen = Numeric.containsHexPrefix(inputValue) ? 2 : 0;
            int digitLen = inputValue.length() - prefixLen;
            if (digitLen % 2 != 0) {
                throw new IllegalArgumentException("Invalid hex string length: " + digitLen);
            }
            for (int i = prefixLen; i < inputValue.length(); i++) {
                if (!isAsciiHexDigit(inputValue.charAt(i))) {
                    throw new IllegalArgumentException("Invalid hex character at index " + i);
                }
            }
            return Numeric.hexStringToByteArray(inputValue);
        }

        private static byte[] parseFixedHexBytes(String inputValue, int expectedLen) {
            if (inputValue == null) {
                throw new IllegalArgumentException("Input value cannot be null");
            }
            int prefixLen = Numeric.containsHexPrefix(inputValue) ? 2 : 0;
            int digitLen = inputValue.length() - prefixLen;
            int expectedDigits = expectedLen * 2;
            if (digitLen != expectedDigits) {
                throw new IllegalArgumentException(
                        "Invalid bytes"
                                + expectedLen
                                + " hex length: expected "
                                + expectedDigits
                                + " digits, got "
                                + digitLen);
            }
            for (int i = prefixLen; i < inputValue.length(); i++) {
                if (!isAsciiHexDigit(inputValue.charAt(i))) {
                    throw new IllegalArgumentException(
                            "Invalid bytes" + expectedLen + " hex character at index " + i);
                }
            }
            return Numeric.hexStringToByteArray(inputValue);
        }
}


