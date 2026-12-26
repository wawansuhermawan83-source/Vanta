package com.wawan.quickeditx;

interface IRemoteFileService {
    void destroy() = 16777114;
    String readText(String path) = 1;
    boolean writeText(String path, String content) = 2;
    int getServiceUid() = 3;
}
