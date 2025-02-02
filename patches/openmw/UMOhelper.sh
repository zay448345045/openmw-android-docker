#!/bin/bash

# Update package list and install packages
pkg update -y
pkg install -y rust python3 cmake make ninja git patchelf termux-elf-cleaner binutils libjpeg-turbo ccache openssl ldd p7zip perl

# Install maturin
pip install maturin

# Create variables
export MORROWIND="/storage/emulated/0/morrowind"
export CONFIG="/storage/emulated/0/alpha3/config/"
export TERMUX="/data/data/com.termux/files/home"
alias tes3cmd='perl tes3cmd'

# Clone the repository
git clone https://gitlab.com/modding-openmw/umo.git
git clone https://gitlab.com/modding-openmw/tes3cmd.git

# Change to the repository directory
cd umo

# Run make install commands
make install

# Add to bin
cp $TERMUX/tes3cmd/tes3cmd /data/data/com.termux/files/usr/bin
cp $TERMUX/umo/dist/umo /data/data/com.termux/files/usr/bin

# Print success message
echo "Installation and setup complete!"
