package com.example.ghostpanel;

interface IPrivilegedFileService {
    String copyFile(String sourcePath, String destinationPath) = 1;
    String deleteFile(String path) = 2;
    void destroy() = 16777114;
}
