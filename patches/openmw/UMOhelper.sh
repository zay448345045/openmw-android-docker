#!/bin/bash

# Update package list and install packages
pkg update -y
pkg install -y rust python3 cmake make ninja git patchelf termux-elf-cleaner binutils libjpeg-turbo ccache openssl ldd p7zip perl

# Install pip
pkg install -y pip

# Install maturin
pip install maturin

# Clone the repository
git clone https://gitlab.com/modding-openmw/umo.git

# Change to the repository directory
cd umo

# Create the local bin directory if it doesn't exist
mkdir -p /data/data/com.termux/files/home/.local/bin

# Run make install commands
make install
make install DEST_BINDIR=/data/data/com.termux/files/home/.local/bin

# Print success message
echo "Installation and setup complete!"
