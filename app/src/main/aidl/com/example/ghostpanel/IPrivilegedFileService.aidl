package com.example.ghostpanel;

interface IPrivilegedFileService {
    boolean copyFile(String sourcePath, String destinationPath);
    boolean deleteFile(String path);
    void destroy() = 16777114;
}
