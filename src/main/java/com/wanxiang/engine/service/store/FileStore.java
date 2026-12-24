package com.wanxiang.engine.service.store;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

/** 本地文件存储端口：供 override、草稿与运行时文件适配器复用的基础文件读写能力。 */
public interface FileStore {

    boolean exists(Path path);

    boolean isDirectory(Path path);

    boolean isRegularFile(Path path);

    void createDirectories(Path path) throws Exception;

    List<Path> list(Path dir) throws Exception;

    List<Path> walk(Path root) throws Exception;

    long size(Path path) throws Exception;

    Instant lastModified(Path path) throws Exception;

    String readString(Path path) throws Exception;

    List<String> readAllLines(Path path) throws Exception;

    byte[] readAllBytes(Path path) throws Exception;

    void writeString(Path path, String content) throws Exception;

    void writeBytes(Path path, byte[] content) throws Exception;

    void appendString(Path path, String content) throws Exception;

    void copy(Path source, Path target, boolean replace) throws Exception;

    void copyTree(Path source, Path target, boolean replace) throws Exception;

    void move(Path source, Path target, boolean replace, boolean atomic) throws Exception;

    void delete(Path path) throws Exception;

    void deleteIfExists(Path path) throws Exception;

    void deleteTree(Path path);

    void writeStringAtomic(Path target, String content) throws Exception;
}
