package dev.smallwright.controller;

import java.io.IOException;

final class WorkerBusyFailure extends IOException {
    WorkerBusyFailure() {
        super("ERROR: Worker busy");
    }
}
