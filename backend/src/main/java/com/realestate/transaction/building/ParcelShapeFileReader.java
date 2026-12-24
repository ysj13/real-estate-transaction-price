package com.realestate.transaction.building;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 브이월드 연속지적도형정보 파일(AL_D002_시도_날짜.zip)을 읽는다.
 * zip 안에 도형 파일(.shp)과 속성 파일(.dbf)이 이름이 같은 한 쌍으로 있고, 도형 파일의 n번째 레코드와 속성 파일의 n번째 레코드가 한 필지다.
 * 필지가 많은 시도는 100만 레코드씩 여러 쌍으로 나뉘어 있어서(경기도는 6쌍) zip 안의 쌍을 모두 읽는다.
 * 시도 하나에 필지가 수백만이라 압축을 풀지 않고 두 파일을 나란히 흘려 읽는다.
 * <ul>
 *   <li>도형 파일: 100바이트 머리 뒤로 레코드가 이어진다. 레코드는 8바이트 머리(레코드 번호, 내용 길이. 큰 자리부터)와
 *       내용(작은 자리부터)이다. 다각형(도형 종류 5)과 빈 도형(0)만 있다.</li>
 *   <li>속성 파일: dBASE III. 머리에 레코드 수와 칸 정의가 있고, 필지 번호는 이름이 A1 인 칸이다.</li>
 * </ul>
 */
final class ParcelShapeFileReader {

    private static final Charset CHARSET = Charset.forName("MS949");
    private static final String PNU_FIELD = "A1";
    private static final String SHAPE_EXTENSION = ".shp";
    private static final String ATTRIBUTE_EXTENSION = ".dbf";
    private static final int SHAPE_FILE_CODE = 9994;
    private static final int SHAPE_HEADER_BYTES = 100;
    private static final int NULL_SHAPE = 0;
    private static final int POLYGON_SHAPE = 5;
    private static final int ATTRIBUTE_HEADER_BYTES = 32;
    private static final int FIELD_BYTES = 32;
    private static final int FIELD_NAME_BYTES = 11;
    private static final int FIELD_LENGTH_AT = 16;
    private static final int FIELDS_END = 0x0D;
    private static final byte DELETED = '*';

    private ParcelShapeFileReader() {
    }

    /**
     * 필지를 차례로 넘긴다. 빈 도형과 지워진 표시가 있는 레코드는 넘기지 않는다.
     *
     * @param onShape 필지 번호와 고리들을 받는다. 고리 하나는 미터 좌표를 x, y, x, y 순서로 늘어놓은 것이다.
     *                false 를 돌려주면 거기서 멈춘다
     * @return 읽은 레코드 수
     * @throws IllegalArgumentException zip 안에 도형 파일이 없거나, 짝이 되는 속성 파일이 없거나, 읽을 수 없는 꼴일 때
     */
    static long readEach(Path zip, BiPredicate<String, double[][]> onShape) {
        try (ZipFile file = new ZipFile(zip.toFile(), CHARSET)) {
            List<? extends ZipEntry> shapeEntries = file.stream()
                    .filter(e -> !e.isDirectory() && e.getName().toLowerCase().endsWith(SHAPE_EXTENSION))
                    .toList();
            if (shapeEntries.isEmpty()) {
                throw new IllegalArgumentException("zip 안에 " + SHAPE_EXTENSION + " 파일이 없습니다: " + zip);
            }
            long records = 0;
            for (ZipEntry shapeEntry : shapeEntries) {
                try (DataInputStream shapes = open(file, shapeEntry);
                     DataInputStream attributes = open(file, attributeEntryOf(file, shapeEntry, zip))) {
                    PairRead read = readPair(shapes, attributes, onShape, zip);
                    records += read.records();
                    if (read.isStopped()) {
                        break;
                    }
                }
            }
            return records;
        } catch (IOException e) {
            throw new UncheckedIOException("연속지적도 파일을 읽지 못했습니다: " + zip, e);
        }
    }

    /**
     * 도형 파일과 속성 파일 한 쌍을 읽은 결과.
     *
     * @param isStopped 받는 쪽이 false 를 돌려줘서 끝까지 읽지 않고 멈췄는지
     */
    private record PairRead(long records, boolean isStopped) {
    }

    /** 도형 파일과 이름이 같은 속성 파일. */
    private static ZipEntry attributeEntryOf(ZipFile file, ZipEntry shapeEntry, Path zip) {
        String shapeName = shapeEntry.getName();
        String attributeName = shapeName.substring(0, shapeName.length() - SHAPE_EXTENSION.length()) + ATTRIBUTE_EXTENSION;
        return file.stream()
                .filter(e -> e.getName().equalsIgnoreCase(attributeName))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("zip 안에 " + attributeName + " 파일이 없습니다: " + zip));
    }

    private static DataInputStream open(ZipFile file, ZipEntry entry) throws IOException {
        return new DataInputStream(new BufferedInputStream(file.getInputStream(entry), 1 << 16));
    }

    private static PairRead readPair(DataInputStream shapes, DataInputStream attributes,
                                     BiPredicate<String, double[][]> onShape, Path zip) throws IOException {
        byte[] header = attributes.readNBytes(ATTRIBUTE_HEADER_BYTES);
        if (header.length < ATTRIBUTE_HEADER_BYTES) {
            throw new IllegalArgumentException("속성 파일의 머리가 잘렸습니다: " + zip);
        }
        ByteBuffer headerValues = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        long recordCount = Integer.toUnsignedLong(headerValues.getInt(4));
        int headerLength = Short.toUnsignedInt(headerValues.getShort(8));
        int recordLength = Short.toUnsignedInt(headerValues.getShort(10));

        // 칸 정의를 차례로 읽어 필지 번호 칸이 레코드의 어디에 있는지 계산한다. 레코드의 첫 바이트는 지워진 표시다
        int consumed = ATTRIBUTE_HEADER_BYTES;
        int fieldOffset = 1;
        int pnuOffset = -1;
        int pnuLength = 0;
        byte[] field = new byte[FIELD_BYTES];
        while (true) {
            int first = attributes.readUnsignedByte();
            consumed++;
            if (first == FIELDS_END) {
                break;
            }
            field[0] = (byte) first;
            attributes.readFully(field, 1, FIELD_BYTES - 1);
            consumed += FIELD_BYTES - 1;
            int fieldLength = Byte.toUnsignedInt(field[FIELD_LENGTH_AT]);
            if (fieldName(field).equals(PNU_FIELD)) {
                pnuOffset = fieldOffset;
                pnuLength = fieldLength;
            }
            fieldOffset += fieldLength;
        }
        if (pnuOffset < 0 || pnuOffset + pnuLength > recordLength) {
            throw new IllegalArgumentException("속성 파일에 필지 번호 칸(" + PNU_FIELD + ")이 없습니다: " + zip);
        }
        attributes.skipNBytes(headerLength - consumed);

        byte[] shapeHeader = shapes.readNBytes(SHAPE_HEADER_BYTES);
        if (shapeHeader.length < SHAPE_HEADER_BYTES || ByteBuffer.wrap(shapeHeader).getInt(0) != SHAPE_FILE_CODE) {
            throw new IllegalArgumentException("도형 파일이 아닙니다: " + zip);
        }

        byte[] attribute = new byte[recordLength];
        byte[] content = new byte[1 << 12];
        long records = 0;
        while (records < recordCount) {
            attributes.readFully(attribute);
            shapes.readInt();
            int contentLength = shapes.readInt() * 2;
            if (content.length < contentLength) {
                content = new byte[contentLength];
            }
            shapes.readFully(content, 0, contentLength);
            records++;
            if (attribute[0] == DELETED) {
                continue;
            }
            double[][] rings = rings(ByteBuffer.wrap(content, 0, contentLength).order(ByteOrder.LITTLE_ENDIAN), zip);
            if (rings == null) {
                continue;
            }
            String pnu = new String(attribute, pnuOffset, pnuLength, CHARSET).trim();
            if (!onShape.test(pnu, rings)) {
                return new PairRead(records, true);
            }
        }
        return new PairRead(records, false);
    }

    /** 칸 이름은 11바이트이고 남는 자리는 0 으로 채워져 있다. */
    private static String fieldName(byte[] field) {
        int length = 0;
        while (length < FIELD_NAME_BYTES && field[length] != 0) {
            length++;
        }
        return new String(field, 0, length, StandardCharsets.US_ASCII).trim();
    }

    /**
     * 도형 레코드의 내용에서 고리들을 꺼낸다.
     * 내용: 도형 종류, 둘러싼 상자(실수 4개), 고리 수, 점 수, 고리마다 첫 점의 순번, 점들(x, y).
     *
     * @return 빈 도형이면 null
     */
    private static double[][] rings(ByteBuffer content, Path zip) {
        int shapeType = content.getInt();
        if (shapeType == NULL_SHAPE) {
            return null;
        }
        if (shapeType != POLYGON_SHAPE) {
            throw new IllegalArgumentException("다각형이 아닌 도형이 있습니다 (도형 종류 " + shapeType + "): " + zip);
        }
        content.position(content.position() + 4 * Double.BYTES);
        int ringCount = content.getInt();
        int pointCount = content.getInt();
        int[] firstPoints = new int[ringCount + 1];
        for (int i = 0; i < ringCount; i++) {
            firstPoints[i] = content.getInt();
        }
        firstPoints[ringCount] = pointCount;
        double[][] rings = new double[ringCount][];
        for (int i = 0; i < ringCount; i++) {
            double[] ring = new double[(firstPoints[i + 1] - firstPoints[i]) * 2];
            for (int j = 0; j < ring.length; j++) {
                ring[j] = content.getDouble();
            }
            rings[i] = ring;
        }
        return rings;
    }
}
