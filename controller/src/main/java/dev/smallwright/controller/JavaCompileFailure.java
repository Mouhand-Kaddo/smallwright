package dev.smallwright.controller;

import dev.smallwright.protocol.CompilerDiagnostics;
import java.io.IOException;

final class JavaCompileFailure extends IOException {
    final CompilerDiagnostics.Report diagnostics;

    JavaCompileFailure() {
        this(null);
    }

    JavaCompileFailure(CompilerDiagnostics.Report diagnostics) {
        super("Java source compilation failed");
        this.diagnostics = diagnostics;
    }
}
