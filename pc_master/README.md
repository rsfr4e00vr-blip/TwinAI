# TwinAI PC Master

Cross-platform command-line controller for Windows, Linux and macOS. Requires Python 3.10+ and no third-party packages.

```bash
python twinai_pc.py pair --host 192.168.1.20 --code 123456
python twinai_pc.py status
python twinai_pc.py chat "Джарвис, продолжи мой проект"
python twinai_pc.py history
python twinai_pc.py teach --name "Моя методика" --instructions "Сначала анализируй требования, затем составляй план."
python twinai_pc.py task "Проверь проект и составь отчёт об ошибках"
python twinai_pc.py projects
python twinai_pc.py unpair
```

The PC stores only the Warehouse address, port and bearer token. It does not download or persist Warehouse conversations, model weights, projects, skills or long-term memory. The token file is placed under the user's configuration directory and restricted to owner read/write on POSIX systems.

**Security warning:** the current Android API uses plain HTTP. Use only on a trusted local Wi-Fi network. Do not forward the Warehouse port to the internet. TLS is a required future milestone.
