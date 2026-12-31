package io.stronger.excel.spring.web;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 管理一次下载专属的临时文件
 *
 * <p>类型：class；源文件：StagedFile.java</p>
 * <p>创建时间：2026/12/31 22:18</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
class StagedFile implements AutoCloseable {

    private final Path path;

    /**
     * 接管本次下载的暂存文件，关闭时将其删除。
     *
     * @param path 服务端为本次请求分配的独立文件路径
     */
    StagedFile(final Path path) {
        this.path = path;
    }

    /**
     * 获取发送附件时用于读取文件和计算长度的路径。
     *
     * @return 本次下载的服务端暂存路径
     */
    Path path() {
        return path;
    }

    /**
     * 打开生成工作簿所需的暂存输出流。
     *
     * @return 由下载服务在发送附件前关闭的输出流
     * @throws IOException 无法打开暂存文件进行写入
     */
    OutputStream output() throws IOException {
        return Files.newOutputStream(path);
    }

    /**
     * 删除本次请求的暂存文件，文件已不存在时直接返回。
     *
     * @throws IOException 暂存文件删除失败
     */
    @Override
    public void close() throws IOException {
        Files.deleteIfExists(path);
    }

    /**
     * 分配本次请求独占的暂存文件
     *
     * <p>类型：interface；源文件：StagedFile.java</p>
     * <p>创建时间：2026/12/31 22:18</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    interface Factory {
        /**
         * 为一次下载创建独立的暂存文件。
         *
         * @return 由下载服务负责清理的暂存文件
         * @throws IOException 暂存文件创建失败
         */
        StagedFile create() throws IOException;
    }
}
