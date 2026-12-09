using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;

namespace OdinDeckPlayniteBridge
{
    internal static class NativeInputInjector
    {
        private const uint INPUT_MOUSE = 0;
        private const uint INPUT_KEYBOARD = 1;

        private const uint MOUSEEVENTF_MOVE = 0x0001;
        private const uint MOUSEEVENTF_LEFTDOWN = 0x0002;
        private const uint MOUSEEVENTF_LEFTUP = 0x0004;
        private const uint MOUSEEVENTF_RIGHTDOWN = 0x0008;
        private const uint MOUSEEVENTF_RIGHTUP = 0x0010;
        private const uint MOUSEEVENTF_MIDDLEDOWN = 0x0020;
        private const uint MOUSEEVENTF_MIDDLEUP = 0x0040;

        private const uint KEYEVENTF_KEYUP = 0x0002;

        private const ushort VK_TAB = 0x09;
        private const ushort VK_RETURN = 0x0D;
        private const ushort VK_MENU = 0x12;
        private const ushort VK_ESCAPE = 0x1B;
        private const ushort VK_LWIN = 0x5B;
        private const ushort VK_F4 = 0x73;
        private const ushort VK_F11 = 0x7A;

        [StructLayout(LayoutKind.Sequential)]
        private struct INPUT
        {
            public uint type;
            public InputUnion U;
        }

        [StructLayout(LayoutKind.Explicit)]
        private struct InputUnion
        {
            [FieldOffset(0)] public MOUSEINPUT mi;
            [FieldOffset(0)] public KEYBDINPUT ki;
            [FieldOffset(0)] public HARDWAREINPUT hi;
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct MOUSEINPUT
        {
            public int dx;
            public int dy;
            public uint mouseData;
            public uint dwFlags;
            public uint time;
            public IntPtr dwExtraInfo;
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct KEYBDINPUT
        {
            public ushort wVk;
            public ushort wScan;
            public uint dwFlags;
            public uint time;
            public IntPtr dwExtraInfo;
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct HARDWAREINPUT
        {
            public uint uMsg;
            public ushort wParamL;
            public ushort wParamH;
        }

        [DllImport("user32.dll", SetLastError = true)]
        private static extern uint SendInput(uint nInputs, INPUT[] pInputs, int cbSize);

        public static BridgeActionResult MoveMouseRelative(int dx, int dy)
        {
            var clampedDx = Math.Max(-400, Math.Min(400, dx));
            var clampedDy = Math.Max(-400, Math.Min(400, dy));
            if (clampedDx == 0 && clampedDy == 0)
            {
                return new BridgeActionResult(true, "No-op delta");
            }
            var inputs = new[]
            {
                new INPUT
                {
                    type = INPUT_MOUSE,
                    U = new InputUnion
                    {
                        mi = new MOUSEINPUT { dx = clampedDx, dy = clampedDy, dwFlags = MOUSEEVENTF_MOVE },
                    },
                },
            };
            var sent = SendInput((uint)inputs.Length, inputs, Marshal.SizeOf(typeof(INPUT)));
            return sent > 0
                ? new BridgeActionResult(true, "Moved")
                : new BridgeActionResult(false, "SendInput mouse move failed");
        }

        public static BridgeActionResult ClickMouse(string button)
        {
            var normalized = (button ?? "left").Trim().ToLowerInvariant();
            uint downFlag;
            uint upFlag;
            switch (normalized)
            {
                case "left":
                    downFlag = MOUSEEVENTF_LEFTDOWN;
                    upFlag = MOUSEEVENTF_LEFTUP;
                    break;
                case "right":
                    downFlag = MOUSEEVENTF_RIGHTDOWN;
                    upFlag = MOUSEEVENTF_RIGHTUP;
                    break;
                case "middle":
                    downFlag = MOUSEEVENTF_MIDDLEDOWN;
                    upFlag = MOUSEEVENTF_MIDDLEUP;
                    break;
                default:
                    return new BridgeActionResult(false, $"Unsupported mouse button: {button}");
            }

            var inputs = new[]
            {
                new INPUT { type = INPUT_MOUSE, U = new InputUnion { mi = new MOUSEINPUT { dwFlags = downFlag } } },
                new INPUT { type = INPUT_MOUSE, U = new InputUnion { mi = new MOUSEINPUT { dwFlags = upFlag } } },
            };
            var sent = SendInput((uint)inputs.Length, inputs, Marshal.SizeOf(typeof(INPUT)));
            return sent == (uint)inputs.Length
                ? new BridgeActionResult(true, $"Clicked {normalized}")
                : new BridgeActionResult(false, "SendInput mouse click failed");
        }

        public static BridgeActionResult SendHotkey(string hotkey)
        {
            var normalized = (hotkey ?? string.Empty).Trim().ToUpperInvariant();
            var sequence = new List<INPUT>();
            switch (normalized)
            {
                case "ESC":
                    AddKeyTap(sequence, VK_ESCAPE);
                    break;
                case "ENTER":
                    AddKeyTap(sequence, VK_RETURN);
                    break;
                case "WIN":
                    AddKeyTap(sequence, VK_LWIN);
                    break;
                case "F11":
                    AddKeyTap(sequence, VK_F11);
                    break;
                case "ALT_TAB":
                    AddKeyCombo(sequence, VK_MENU, VK_TAB);
                    break;
                case "ALT_F4":
                    AddKeyCombo(sequence, VK_MENU, VK_F4);
                    break;
                default:
                    return new BridgeActionResult(false, $"Unsupported hotkey: {hotkey}");
            }

            var arr = sequence.ToArray();
            var sent = SendInput((uint)arr.Length, arr, Marshal.SizeOf(typeof(INPUT)));
            return sent == (uint)arr.Length
                ? new BridgeActionResult(true, $"Sent {normalized}")
                : new BridgeActionResult(false, "SendInput hotkey failed");
        }

        private static void AddKeyTap(List<INPUT> list, ushort vk)
        {
            list.Add(KeyInput(vk, keyUp: false));
            list.Add(KeyInput(vk, keyUp: true));
        }

        private static void AddKeyCombo(List<INPUT> list, ushort modifierVk, ushort keyVk)
        {
            list.Add(KeyInput(modifierVk, keyUp: false));
            list.Add(KeyInput(keyVk, keyUp: false));
            list.Add(KeyInput(keyVk, keyUp: true));
            list.Add(KeyInput(modifierVk, keyUp: true));
        }

        private static INPUT KeyInput(ushort vk, bool keyUp) =>
            new INPUT
            {
                type = INPUT_KEYBOARD,
                U = new InputUnion
                {
                    ki = new KEYBDINPUT
                    {
                        wVk = vk,
                        dwFlags = keyUp ? KEYEVENTF_KEYUP : 0u,
                    },
                },
            };
    }
}
