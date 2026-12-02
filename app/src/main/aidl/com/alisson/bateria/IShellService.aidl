package com.alisson.bateria;

interface IShellService {
    // Método de encerramento definido pelo servidor do Shizuku
    void destroy() = 16777114;
    // Recebe o comando já separado em argumentos (sem shell => sem injeção)
    String exec(in String[] argv) = 1;
}
