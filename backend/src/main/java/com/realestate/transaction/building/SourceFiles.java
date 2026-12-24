package com.realestate.transaction.building;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** 폴더에서 브이월드 제공 파일을 찾는다. 파일은 시도마다 하나씩이고 이름에 시도 코드와 날짜가 붙어 있다. */
final class SourceFiles {

    private SourceFiles() {
    }

    /**
     * @param pattern 파일 이름 꼴. 예: AL_D167_*.zip
     * @return 이름 순서로 늘어놓은 파일들
     * @throws IllegalArgumentException 폴더가 없거나 맞는 파일이 하나도 없을 때
     */
    static List<Path> find(Path directory, String pattern) {
        // 꼴에 든 * 는 윈도우에서 경로로 만들 수 없는 글자라 안내 글은 문자열로 잇는다
        String missing = "파일이 없습니다: " + directory + " 폴더의 " + pattern;
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory, pattern)) {
            stream.forEach(files::add);
        } catch (IOException e) {
            throw new IllegalArgumentException(missing, e);
        }
        if (files.isEmpty()) {
            throw new IllegalArgumentException(missing);
        }
        files.sort(null);
        return files;
    }
}
