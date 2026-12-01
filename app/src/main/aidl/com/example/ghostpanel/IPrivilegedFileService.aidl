package com.example.ghostpanel;

interface IPrivilegedFileService {
    boolean copyFile(String sourcePath, String destinationPath) = 1;
    boolean deleteFile(String path) = 2;
    void destroy() = 16777114;
}
