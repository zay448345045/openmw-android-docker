#!/bin/bash

echo "This will build the UQM Docker image with sudo privileges."
read -p "Continue? (y/n): " -n 1 -r
echo
if [[ $REPLY =~ ^[Yy]$ ]]; then
    read -p "Verbose output? (y/n): " -n 1 -r
    echo
    if [[ $REPLY =~ ^[Yy]$ ]]; then
        sudo docker build --output=. -t uqm . --progress=plain |& tee output.log
        echo "Build completed with verbose output!"
    else
        sudo docker build --output=. -t uqm .
        echo "Build completed!"
        echo "All files in the exports folder."
    fi
else
    echo "Build cancelled."
fi
