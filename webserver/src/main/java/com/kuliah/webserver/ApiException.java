package com.kuliah.webserver;

public class ApiException extends RuntimeException {

    private final int status;

    public ApiException(int status, String pesan) {
        super(pesan);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}
