#!/usr/bin/env python3
"""TahaMic Windows receiver: local TCP/USB audio + Bluetooth Classic RFCOMM."""

from __future__ import annotations

import argparse
import asyncio
import socket
import sys
import threading
import traceback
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
BLUETOOTH_SPP_UUID = "00001101-0000-1000-8000-00805F9B34FB"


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


class AudioFramePlayer:
    """Reassembles arbitrary TCP/RFCOMM chunks into fixed-size PCM frames."""

    def __init__(self, stream: sd.OutputStream) -> None:
        self.stream = stream
        self.pending = bytearray()

    def feed(self, chunk: bytes | bytearray) -> None:
        self.pending.extend(chunk)
        while len(self.pending) >= FRAME_BYTES:
            frame = bytes(self.pending[:FRAME_BYTES])
            del self.pending[:FRAME_BYTES]
            self.stream.write(np.frombuffer(frame, dtype="<i2"))

    def finish(self) -> None:
        if len(self.pending) >= 2:
            usable = len(self.pending) - (len(self.pending) % 2)
            frame = bytes(self.pending[:usable]).ljust(FRAME_BYTES, b"\x00")
            self.stream.write(np.frombuffer(frame, dtype="<i2"))
        self.pending.clear()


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


def play_tcp_client(
    conn: socket.socket,
    stream: sd.OutputStream,
    playback_lock: threading.Lock,
) -> None:
    if not playback_lock.acquire(blocking=False):
        print("Audio output is busy; refusing the additional TCP client.")
        return

    player = AudioFramePlayer(stream)
    received = 0
    try:
        conn.settimeout(15.0)
        while True:
            try:
                chunk = conn.recv(8192)
            except socket.timeout:
                print("No audio data for 15 seconds; closing this connection.")
                break
            if not chunk:
                break
            received += len(chunk)
            player.feed(chunk)
    finally:
        player.finish()
        playback_lock.release()

    print(f"TCP client disconnected; received {received:,} audio bytes.")


async def handle_bluetooth_client(client, stream, playback_lock, stop_event) -> None:
    from winrt.windows.storage.streams import DataReader, InputStreamOptions

    if not playback_lock.acquire(blocking=False):
        print("Bluetooth client refused: another audio connection is active.")
        client.close()
        return

    player = AudioFramePlayer(stream)
    reader = None
    received = 0
    try:
        reader = DataReader(client.input_stream)
        reader.input_stream_options = InputStreamOptions.partial
        print("Bluetooth phone connected.")
        while not stop_event.is_set():
            try:
                size = await asyncio.wait_for(reader.load_async(8192), timeout=0.5)
            except asyncio.TimeoutError:
                continue
            if size == 0:
                break
            chunk = bytearray(size)
            reader.read_bytes(chunk)
            received += size
            player.feed(chunk)
    except Exception as exc:
        if not stop_event.is_set():
            print(f"Bluetooth stream ended: {exc}")
    finally:
        player.finish()
        try:
            if reader is not None:
                reader.close()
        except Exception:
            pass
        try:
            client.close()
        except Exception:
            pass
        playback_lock.release()
        print(f"Bluetooth client disconnected; received {received:,} audio bytes.")


async def run_bluetooth_rfcomm_server(stream, playback_lock, stop_event) -> None:
    from winrt.windows.devices.bluetooth.rfcomm import RfcommServiceProvider, RfcommServiceId
    from winrt.windows.networking.sockets import SocketProtectionLevel, StreamSocketListener

    provider = await RfcommServiceProvider.create_async(RfcommServiceId.serial_port)
    listener = StreamSocketListener()
    loop = asyncio.get_running_loop()
    incoming = asyncio.Queue()
    tasks: set[asyncio.Task] = set()

    def on_connection_received(_sender, args) -> None:
        client = args.socket
        try:
            loop.call_soon_threadsafe(incoming.put_nowait, client)
        except RuntimeError:
            try:
                client.close()
            except Exception:
                pass

    event_token = listener.add_connection_received(on_connection_received)
    try:
        await listener.bind_service_name_with_protection_level_async(
            provider.service_id.as_string(),
            SocketProtectionLevel.BLUETOOTH_ENCRYPTION_WITH_AUTHENTICATION,
        )
        # Use the one-argument overload supported by the PyWinRT 3.x projection.
        # The two-argument overload is exposed under a distinct projected name in 3.x.
        provider.start_advertising(listener)
        print(f"Bluetooth Classic RFCOMM ready (SPP UUID {BLUETOOTH_SPP_UUID}).")

        while not stop_event.is_set():
            try:
                client = await asyncio.wait_for(incoming.get(), timeout=0.5)
            except asyncio.TimeoutError:
                continue

            task = asyncio.create_task(
                handle_bluetooth_client(client, stream, playback_lock, stop_event)
            )
            tasks.add(task)
            task.add_done_callback(tasks.discard)
    finally:
        for task in tuple(tasks):
            task.cancel()
        if tasks:
            await asyncio.gather(*tuple(tasks), return_exceptions=True)
        try:
            listener.remove_connection_received(event_token)
        except Exception:
            pass
        try:
            provider.stop_advertising()
        except Exception:
            pass
        try:
            listener.close()
        except Exception:
            pass


def bluetooth_rfcomm_thread(stream, playback_lock, stop_event) -> None:
    if sys.platform != "win32":
        return
    try:
        asyncio.run(run_bluetooth_rfcomm_server(stream, playback_lock, stop_event))
    except ImportError as exc:
        print(f"Bluetooth support could not load its Windows components: {exc}")
    except Exception as exc:
        print(f"Bluetooth RFCOMM could not start: {exc}")
        traceback.print_exc()
        print("Check that Bluetooth is enabled and that this PC has a working Bluetooth adapter.")


def main() -> int:
    global TCP_PORT, DISCOVERY_PORT

    parser = argparse.ArgumentParser(description="TahaMic local Windows audio receiver")
    parser.add_argument("--device", type=int, help="sounddevice output device index")
    parser.add_argument("--tcp-port", type=int, default=TCP_PORT)
    parser.add_argument("--discovery-port", type=int, default=DISCOVERY_PORT)
    args = parser.parse_args()

    print("TahaMic Windows Receiver")
    print("Local-only connection; no app key, token, or internet required.")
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

    TCP_PORT, DISCOVERY_PORT = args.tcp_port, args.discovery_port

    stop_event = threading.Event()
    playback_lock = threading.Lock()

    discovery_thread = threading.Thread(
        target=discovery_responder,
        args=(stop_event,),
        daemon=True,
        name="TahaMic-UDPDiscovery",
    )
    discovery_thread.start()

    bluetooth_thread = threading.Thread(
        target=bluetooth_rfcomm_thread,
        args=(stream, playback_lock, stop_event),
        daemon=True,
        name="TahaMic-Bluetooth",
    )
    bluetooth_thread.start()

    server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    try:
        server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        server.bind(("0.0.0.0", TCP_PORT))
        server.listen(1)
        print(f"TCP audio receiver listening on port {TCP_PORT}.")
        print("Open TahaMic and choose Wi-Fi, USB, or Bluetooth.")
        print("On the Windows firewall prompt, allow access on Private networks only.\n")
        while True:
            conn, address = server.accept()
            print(f"TCP phone connected: {address[0]}:{address[1]}")
            with conn:
                play_tcp_client(conn, stream, playback_lock)
    except KeyboardInterrupt:
        print("\nStopping TahaMic receiver…")
    except OSError as exc:
        print(f"Server error: {exc}")
        return 3
    finally:
        stop_event.set()
        server.close()
        bluetooth_thread.join(timeout=3.0)
        try:
            stream.stop()
            stream.close()
        except Exception:
            pass
    return 0


if __name__ == "__main__":
    sys.exit(main())
