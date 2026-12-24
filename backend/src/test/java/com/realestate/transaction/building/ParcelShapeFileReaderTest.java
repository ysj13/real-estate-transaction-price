package com.realestate.transaction.building;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ParcelShapeFileReaderTest {

    private static final Charset CHARSET = Charset.forName("MS949");

    /**
     * 테스트 파일에 넣을 필지 한 줄.
     *
     * @param rings     고리들. 고리 하나는 미터 좌표를 x, y, x, y 순서로 늘어놓은 것. null 이면 빈 도형
     * @param isDeleted 속성 파일에서 지워진 표시가 붙은 레코드인지
     */
    record Parcel(String pnu, double[][] rings, boolean isDeleted) {

        Parcel(String pnu, double[]... rings) {
            this(pnu, rings, false);
        }
    }

    @TempDir
    private Path directory;

    @Test
    void 도형과_속성을_순서대로_짝지어_필지_번호와_고리를_넘긴다() throws IOException {
        double[] outer = square(200_000, 600_000, 100);
        double[] hole = square(200_040, 600_040, 20);
        Path zip = zip(directory.resolve("AL_D002_00_20260101.zip"),
                new Parcel("0000000000100010000", outer, hole),
                new Parcel("0000000000100020000", square(200_100, 600_000, 10)));

        List<String> parcels = new ArrayList<>();
        List<double[][]> shapes = new ArrayList<>();
        long records = ParcelShapeFileReader.readEach(zip, (pnu, rings) -> {
            parcels.add(pnu);
            shapes.add(rings);
            return true;
        });

        assertThat(records).isEqualTo(2);
        assertThat(parcels).containsExactly("0000000000100010000", "0000000000100020000");
        assertThat(shapes.get(0)).hasNumberOfRows(2);
        assertThat(shapes.get(0)[0]).containsExactly(outer);
        assertThat(shapes.get(0)[1]).containsExactly(hole);
        assertThat(shapes.get(1)).hasNumberOfRows(1);
        assertThat(shapes.get(1)[0]).containsExactly(square(200_100, 600_000, 10));
    }

    @Test
    void 빈_도형과_지워진_레코드는_넘기지_않지만_짝은_어긋나지_않는다() throws IOException {
        Path zip = zip(directory.resolve("AL_D002_00_20260101.zip"),
                new Parcel("0000000000100010000", (double[][]) null, false),
                new Parcel("0000000000100020000", new double[][] {square(200_000, 600_000, 10)}, true),
                new Parcel("0000000000100030000", square(200_100, 600_000, 10)));

        List<String> parcels = new ArrayList<>();
        List<double[][]> shapes = new ArrayList<>();
        long records = ParcelShapeFileReader.readEach(zip, (pnu, rings) -> {
            parcels.add(pnu);
            shapes.add(rings);
            return true;
        });

        assertThat(records).isEqualTo(3);
        assertThat(parcels).containsExactly("0000000000100030000");
        assertThat(shapes.get(0)[0]).containsExactly(square(200_100, 600_000, 10));
    }

    @Test
    void 받는_쪽이_false_를_돌려주면_거기서_멈춘다() throws IOException {
        Path zip = zip(directory.resolve("AL_D002_00_20260101.zip"),
                new Parcel("0000000000100010000", square(200_000, 600_000, 10)),
                new Parcel("0000000000100020000", square(200_100, 600_000, 10)));

        long records = ParcelShapeFileReader.readEach(zip, (pnu, rings) -> false);

        assertThat(records).isEqualTo(1);
    }

    @Test
    void zip_안에_도형과_속성이_여러_쌍이면_모든_쌍을_읽는다() throws IOException {
        Path zip = zip(directory.resolve("AL_D002_00_20260101.zip"), List.of(
                List.of(new Parcel("0000000000100010000", square(200_000, 600_000, 10))),
                List.of(new Parcel("0000000000100020000", square(200_100, 600_000, 10)),
                        new Parcel("0000000000100030000", square(200_200, 600_000, 10))),
                List.of(new Parcel("0000000000100040000", square(200_300, 600_000, 10)))));

        List<String> parcels = new ArrayList<>();
        List<double[][]> shapes = new ArrayList<>();
        long records = ParcelShapeFileReader.readEach(zip, (pnu, rings) -> {
            parcels.add(pnu);
            shapes.add(rings);
            return true;
        });

        assertThat(records).isEqualTo(4);
        assertThat(parcels).containsExactlyInAnyOrder("0000000000100010000", "0000000000100020000",
                "0000000000100030000", "0000000000100040000");
        // 필지 번호와 도형이 같은 쌍에서 나왔는지: 쌍이 어긋나면 다른 필지의 도형이 붙는다
        assertThat(shapes.get(parcels.indexOf("0000000000100010000"))[0]).containsExactly(square(200_000, 600_000, 10));
        assertThat(shapes.get(parcels.indexOf("0000000000100030000"))[0]).containsExactly(square(200_200, 600_000, 10));
        assertThat(shapes.get(parcels.indexOf("0000000000100040000"))[0]).containsExactly(square(200_300, 600_000, 10));
    }

    @Test
    void 받는_쪽이_false_를_돌려주면_다음_쌍도_읽지_않는다() throws IOException {
        Path zip = zip(directory.resolve("AL_D002_00_20260101.zip"), List.of(
                List.of(new Parcel("0000000000100010000", square(200_000, 600_000, 10))),
                List.of(new Parcel("0000000000100020000", square(200_100, 600_000, 10)))));

        long records = ParcelShapeFileReader.readEach(zip, (pnu, rings) -> false);

        assertThat(records).isEqualTo(1);
    }

    @Test
    void 도형_파일과_이름이_같은_속성_파일이_없으면_예외() throws IOException {
        Path zip = directory.resolve("AL_D002_00_20260101.zip");
        List<Parcel> parcels = List.of(new Parcel("0000000000100010000", square(200_000, 600_000, 10)));
        try (OutputStream out = Files.newOutputStream(zip);
             ZipOutputStream entries = new ZipOutputStream(out)) {
            entries.putNextEntry(new ZipEntry("AL_D002_00_20260101.shp"));
            entries.write(shapeFile(parcels));
            entries.closeEntry();
            entries.putNextEntry(new ZipEntry("AL_D002_00_20260101(2).dbf"));
            entries.write(attributeFile(parcels, "A1"));
            entries.closeEntry();
        }

        assertThatThrownBy(() -> ParcelShapeFileReader.readEach(zip, (pnu, rings) -> true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("AL_D002_00_20260101.dbf");
    }

    @Test
    void zip_안에_도형_파일이_없으면_예외() throws IOException {
        Path zip = directory.resolve("AL_D002_00_20260101.zip");
        try (OutputStream out = Files.newOutputStream(zip);
             ZipOutputStream entries = new ZipOutputStream(out)) {
            entries.putNextEntry(new ZipEntry("AL_D002_00_20260101.dbf"));
            entries.write(attributeFile(List.of(), "A1"));
            entries.closeEntry();
        }

        assertThatThrownBy(() -> ParcelShapeFileReader.readEach(zip, (pnu, rings) -> true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(".shp");
    }

    @Test
    void 속성_파일에_필지_번호_칸이_없으면_예외() throws IOException {
        Path zip = directory.resolve("AL_D002_00_20260101.zip");
        List<Parcel> parcels = List.of(new Parcel("0000000000100010000", square(200_000, 600_000, 10)));
        try (OutputStream out = Files.newOutputStream(zip);
             ZipOutputStream entries = new ZipOutputStream(out)) {
            entries.putNextEntry(new ZipEntry("AL_D002_00_20260101.shp"));
            entries.write(shapeFile(parcels));
            entries.closeEntry();
            entries.putNextEntry(new ZipEntry("AL_D002_00_20260101.dbf"));
            entries.write(attributeFile(parcels, "B1"));
            entries.closeEntry();
        }

        assertThatThrownBy(() -> ParcelShapeFileReader.readEach(zip, (pnu, rings) -> true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("A1");
    }

    /** 왼쪽 아래 모서리가 (x, y) 이고 한 변이 size 미터인 닫힌 정사각형 고리. */
    static double[] square(double x, double y, double size) {
        return new double[] {x, y, x, y + size, x + size, y + size, x + size, y, x, y};
    }

    /** 실제 파일처럼 zip 안에 같은 이름의 도형 파일과 속성 파일을 넣는다. */
    static Path zip(Path zip, Parcel... parcels) throws IOException {
        return zip(zip, List.of(List.of(parcels)));
    }

    /**
     * 필지가 많은 시도의 파일처럼 zip 안에 도형 파일과 속성 파일을 여러 쌍 넣는다.
     * 실제 파일은 둘째 쌍부터 이름 뒤에 (2), (3) 이 붙고, 번호가 붙은 쌍이 붙지 않은 쌍보다 앞에 들어 있다.
     *
     * @param pairs 쌍마다 들어갈 필지. 첫 묶음이 번호가 붙지 않은 쌍이다
     */
    static Path zip(Path zip, List<List<Parcel>> pairs) throws IOException {
        String name = zip.getFileName().toString().replace(".zip", "");
        try (OutputStream out = Files.newOutputStream(zip);
             ZipOutputStream entries = new ZipOutputStream(out)) {
            for (int i = 1; i < pairs.size(); i++) {
                putPair(entries, name + "(" + (i + 1) + ")", pairs.get(i));
            }
            putPair(entries, name, pairs.get(0));
        }
        return zip;
    }

    private static void putPair(ZipOutputStream entries, String name, List<Parcel> parcels) throws IOException {
        entries.putNextEntry(new ZipEntry(name + ".dbf"));
        entries.write(attributeFile(parcels, "A1"));
        entries.closeEntry();
        entries.putNextEntry(new ZipEntry(name + ".shp"));
        entries.write(shapeFile(parcels));
        entries.closeEntry();
    }

    /** 도형 파일. 100바이트 머리 뒤에 레코드마다 머리(큰 자리부터)와 내용(작은 자리부터)을 적는다. */
    private static byte[] shapeFile(List<Parcel> parcels) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteBuffer header = ByteBuffer.allocate(100);
        header.putInt(0, 9994);
        header.order(ByteOrder.LITTLE_ENDIAN).putInt(28, 1000).putInt(32, 5);
        out.writeBytes(header.array());
        int number = 1;
        for (Parcel parcel : parcels) {
            byte[] content = shapeContent(parcel.rings());
            out.writeBytes(ByteBuffer.allocate(8).putInt(number++).putInt(content.length / 2).array());
            out.writeBytes(content);
        }
        return out.toByteArray();
    }

    private static byte[] shapeContent(double[][] rings) {
        if (rings == null) {
            return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(0).array();
        }
        int points = 0;
        for (double[] ring : rings) {
            points += ring.length / 2;
        }
        ByteBuffer content = ByteBuffer.allocate(4 + 32 + 4 + 4 + 4 * rings.length + 16 * points)
                .order(ByteOrder.LITTLE_ENDIAN);
        content.putInt(5);
        // 둘러싼 상자는 읽는 쪽이 쓰지 않으므로 0 으로 둔다
        content.position(content.position() + 32);
        content.putInt(rings.length).putInt(points);
        int firstPoint = 0;
        for (double[] ring : rings) {
            content.putInt(firstPoint);
            firstPoint += ring.length / 2;
        }
        for (double[] ring : rings) {
            for (double value : ring) {
                content.putDouble(value);
            }
        }
        return content.array();
    }

    /**
     * 속성 파일. 칸은 실제 파일의 앞 세 개만 둔다: A0 일련번호(숫자 9), 필지 번호(글자 19), A2 법정동코드(글자 10).
     *
     * @param pnuFieldName 필지 번호 칸의 이름. 실제 파일은 A1 이다
     */
    private static byte[] attributeFile(List<Parcel> parcels, String pnuFieldName) {
        int headerLength = 32 + 32 * 3 + 1;
        int recordLength = 1 + 9 + 19 + 10;
        ByteBuffer file = ByteBuffer.allocate(headerLength + recordLength * parcels.size() + 1)
                .order(ByteOrder.LITTLE_ENDIAN);
        file.put((byte) 3);
        file.putInt(4, parcels.size()).putShort(8, (short) headerLength).putShort(10, (short) recordLength);
        field(file, 32, "A0", 'N', 9);
        field(file, 64, pnuFieldName, 'C', 19);
        field(file, 96, "A2", 'C', 10);
        file.put(128, (byte) 0x0D);
        file.position(headerLength);
        int number = 1;
        for (Parcel parcel : parcels) {
            file.put((byte) (parcel.isDeleted() ? '*' : ' '));
            file.put("%9d".formatted(number++).getBytes(CHARSET));
            file.put("%-19s".formatted(parcel.pnu()).getBytes(CHARSET));
            file.put("%-10s".formatted(parcel.pnu().substring(0, 10)).getBytes(CHARSET));
        }
        file.put((byte) 0x1A);
        return file.array();
    }

    /** 칸 정의 32바이트. 이름은 11바이트, 종류는 12번째, 길이는 17번째 바이트다. */
    private static void field(ByteBuffer file, int at, String name, char type, int length) {
        file.put(at, name.getBytes(CHARSET));
        file.put(at + 11, (byte) type);
        file.put(at + 16, (byte) length);
    }
}
