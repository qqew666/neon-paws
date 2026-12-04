//go:build windows

package main

import (
	"archive/zip"
	"bytes"
	"crypto/sha256"
	_ "embed"
	"fmt"
	"io"
	"os"
	"os/exec"
	"path/filepath"
	"syscall"
	"unsafe"
)

//go:embed payload.zip
var payload []byte

func main() {
	if err := run(); err != nil {
		message, _ := syscall.UTF16PtrFromString("Не удалось открыть Neon Paws.\n\n" + err.Error())
		title, _ := syscall.UTF16PtrFromString("Neon Paws Launcher")
		box := syscall.NewLazyDLL("user32.dll").NewProc("MessageBoxW")
		box.Call(0, uintptr(unsafe.Pointer(message)), uintptr(unsafe.Pointer(title)), 0x10)
		os.Exit(1)
	}
}

func run() error {
	local := os.Getenv("LOCALAPPDATA")
	if local == "" {
		var err error
		local, err = os.UserCacheDir()
		if err != nil {
			return err
		}
	}
	cache := filepath.Join(local, "NeonPaws", "launcher")
	if err := os.MkdirAll(cache, 0700); err != nil {
		return err
	}
	digest := sha256.Sum256(payload)
	folder := filepath.Join(cache, fmt.Sprintf("%x", digest[:12]))
	if !complete(folder) {
		if err := install(cache, folder); err != nil {
			return err
		}
	}
	java := filepath.Join(folder, "java", "bin", "javaw.exe")
	launcher := filepath.Join(folder, "neon-paws-launcher.jar")
	command := exec.Command(java, "-jar", launcher)
	command.Dir = folder
	return command.Run()
}

func complete(folder string) bool {
	for _, name := range []string{"neon-paws-launcher.jar", "java/bin/javaw.exe", "java/lib/modules"} {
		info, err := os.Stat(filepath.Join(folder, filepath.FromSlash(name)))
		if err != nil || !info.Mode().IsRegular() || info.Size() == 0 {
			return false
		}
	}
	return true
}

func install(cache, folder string) error {
	reader, err := zip.NewReader(bytes.NewReader(payload), int64(len(payload)))
	if err != nil {
		return err
	}
	staging, err := os.MkdirTemp(cache, ".stage-")
	if err != nil {
		return err
	}
	defer os.RemoveAll(staging)
	for _, file := range reader.File {
		if err := extract(staging, file); err != nil {
			return err
		}
	}
	if !complete(staging) {
		return fmt.Errorf("неполный архив Java или лаунчера")
	}
	if err := os.Rename(staging, folder); err != nil && !complete(folder) {
		return err
	}
	return nil
}

func extract(root string, file *zip.File) error {
	name := filepath.FromSlash(file.Name)
	if !filepath.IsLocal(name) || file.Mode()&os.ModeSymlink != 0 {
		return fmt.Errorf("некорректный путь в архиве")
	}
	path := filepath.Join(root, name)
	if file.FileInfo().IsDir() {
		return os.MkdirAll(path, 0700)
	}
	if err := os.MkdirAll(filepath.Dir(path), 0700); err != nil {
		return err
	}
	input, err := file.Open()
	if err != nil {
		return err
	}
	defer input.Close()
	output, err := os.OpenFile(path, os.O_WRONLY|os.O_CREATE|os.O_EXCL, 0600)
	if err != nil {
		return err
	}
	_, copyErr := io.Copy(output, input)
	closeErr := output.Close()
	if copyErr != nil {
		return copyErr
	}
	return closeErr
}
