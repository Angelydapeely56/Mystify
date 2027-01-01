#!/bin/bash
# Build Mystify for Linux
set -e

# Install system dependencies
sudo apt-get update -y
sudo apt-get install -y build-essential pkg-config libasound2-dev libpulse-dev libwayland-dev libx11-dev libxcb-dev libdbus-1-dev

# Ensure Rust is installed
which cargo || (curl --proto '=https' --tlsv1.2 -sSf https://sh.rustup.rs | sh -s -- -y)
export PATH="$HOME/.cargo/bin:$PATH"

# Build
export PKG_CONFIG_PATH=/usr/lib/x86_64-linux-gnu/pkgconfig
cargo build --locked --release -p mystify

echo "Build complete: target/release/Mystify"