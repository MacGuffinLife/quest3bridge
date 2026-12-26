package com.example.bridge;

interface IShizukuShellService {
    void destroy() = 16777114;
    String execWhitelistedCommand(in String[] args) = 1;
    int getUid() = 2;
}
