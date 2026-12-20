#!/usr/bin/env python3
"""TahaMic Windows receiver: local UDP discovery + raw PCM over TCP."""

from __future__ import annotations

import argparse
import socket
import sys
import threading
from typing import Optional

import numpy as np
import sounddevice as sd

TCP_PORT = 8875
DISCOVERY_PORT = 8876
DISCOVERY_REQUEST = b"TAHAMIC_DISCOVER"
DISCOVERY_RESPONSE = b"TAHAMIC_SERVER|8875|"
SAMPLE_RATE = 48_000
CHANNELS = 1
FRAME_SAMPLES = 960
FRAME_BYTES = FRAME_SAMPLES * 2


def choose_output_device(requested: Optional[int]) -> int:
    devices = sd.query_devices()
    output_devices = [(i, d) for i, d in enumerate(devices) if d["max_output_channels"] >= 1]

    if requested is not None:
        if requested < 0 or requested >= len(devices):
            raise ValueError(f"Device index {requested} is out of range.")
        if devices[requested]["max_output_channels"] < 1:
            raise ValueError(f"Device {requested} is not an output device.")
        return requested

    for index, device in output_devices:
        name = device["name"].lower()
        if "cable input" in name or "vb-audio" in name or "vb audio" in name:
            return index

    print("\nVB-CABLE output was not detected automatically.")
    print("Available output devices:")
    for index, device in output_devices:
        print(f"  {index}: {device['name']}")
    while True:
        choice = input("Enter the number of 'CABLE Input' (or X to exit): ").strip()
        if choice.lower() == "x":
            raise SystemExit(0)
        try:
            index = int(choice)
            if index in dict(output_devices):
                return index
        except ValueError:
            pass
        print("Invalid output device index.")


def discovery_responder(stop_event: threading.Event) -> None:
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        sock.bind(("0.0.0.0", DISCOVERY_PORT))
        sock.settimeout(1.0)
        hostname = socket.gethostname().encode("utf-8", errors="replace")[:80]
        response = DISCOVERY_RESPONSE + hostname
        print(f"UDP discovery listening on port {DISCOVERY_PORT}…")
        while not stop_event.is_set():
            try:
                payload, address = sock.recvfrom(1024)
                if payload == DISCOVERY_REQUEST:
                    sock.sendto(response, address)
            except socket.timeout:
                continue
    except OSError as exc:
        print(f"Discovery listener error: {exc}")
    finally:
        sock.close()


def play_client(conn: socket.socket, stream: sd.OutputStream) -> None:
    pending = bytearray()
    received = 0
    conn.settimeout(15.0)
    while True:
        try:
            chunk = conn.recv(8192)
        except socket.timeout:
            print("No audio data for 15 seconds; closing this connection.")
            break
        if not chunk:
            break
        pending.extend(chunk)
        received += len(chunk)
        while len(pending) >= FRAME_BYTES:
            frame = bytes(pending[:FRAME_BYTES])
            del pending[:FRAME_BYTES]
            samples = np.frombuffer(frame, dtype="<i2")
            stream.write(samples)

    if len(pending) >= 2:
        usable = len(pending) - (len(pending) % 2)
        frame = bytes(pending[:usable]).ljust(FRAME_BYTES, b"\x00")
        stream.write(np.frombuffer(frame, dtype="<i2"))
    print(f"Client disconnected; received {received:,} audio bytes.")


def main() -> int:
    global TCP_PORT, DISCOVERY_PORT
    parser = argparse.ArgumentParser(description="TahaMic local Windows audio receiver")
    parser.add_argument("--device", type=int, help="sounddevice output device index")
    parser.add_argument("--tcp-port", type=int, default=TCP_PORT)
    parser.add_argument("--discovery-port", type=int, default=DISCOVERY_PORT)
    args = parser.parse_args()

    TCP_PORT, DISCOVERY_PORT = args.tcp_port, args.discovery_port

    print("TahaMic Windows Receiver")
    print("Local-only connection; no key, token, or internet required.")
    try:
        device_index = choose_output_device(args.device)
        device = sd.query_devices(device_index)
        print(f"Audio output: [{device_index}] {device['name']}")
        stream = sd.OutputStream(
            device=device_index,
            samplerate=SAMPLE_RATE,
            channels=CHANNELS,
            dtype="int16",
            blocksize=FRAME_SAMPLES,
            latency="low",
        )
        stream.start()
    except Exception as exc:
        print(f"Audio setup failed: {exc}")
        return 2

    stop_event = threading.Event()
    discovery_thread = threading.Thread(target=discovery_responder, args=(stop_event,), daemon=True)
    discovery_thread.start()

    server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    try:
        server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        server.bind(("0.0.0.0", TCP_PORT))
        server.listen(1)
        print(f"TCP audio receiver listening on port {TCP_PORT}.")
        print("Open TahaMic on your phone and tap 'Find PC'.")
        print("On the Windows firewall prompt, allow access on Private networks only.\n")
        while True:
            conn, address = server.accept()
            print(f"Phone connected: {address[0]}:{address[1]}")
            with conn:
                try:
                    play_client(conn, stream)
                except Exception as exc:
                    print(f"Audio stream error: {exc}")
    except KeyboardInterrupt:
        print("\nStopping TahaMic receiver…")
    except OSError as exc:
        print(f"Server error: {exc}")
        return 3
    finally:
        stop_event.set()
        server.close()
        try:
            stream.stop()
            stream.close()
        except Exception:
            pass
    return 0


if __name__ == "__main__":
    sys.exit(main())
