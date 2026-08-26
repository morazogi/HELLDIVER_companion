using System;
using System.Runtime.InteropServices;

namespace HDWristPadCompanion.Services
{
    public class InputSimulator
    {
        [StructLayout(LayoutKind.Sequential)]
        struct INPUT
        {
            public uint type;
            public InputUnion U;
            public static int Size => Marshal.SizeOf(typeof(INPUT));
        }

        [StructLayout(LayoutKind.Explicit)]
        struct InputUnion
        {
            [FieldOffset(0)]
            public KEYBDINPUT ki;
        }

        [StructLayout(LayoutKind.Sequential)]
        struct KEYBDINPUT
        {
            public ushort wVk;
            public ushort wScan;
            public uint dwFlags;
            public uint time;
            public IntPtr dwExtraInfo;
        }

        [DllImport("user32.dll", SetLastError = true)]
        static extern uint SendInput(uint nInputs, INPUT[] pInputs, int cbSize);

        const uint INPUT_KEYBOARD = 1;
        const uint KEYEVENTF_EXTENDEDKEY = 0x0001;
        const uint KEYEVENTF_KEYUP = 0x0002;
        const uint KEYEVENTF_SCANCODE = 0x0008;

        const ushort SCANCODE_LCTRL = 0x1D;
        const ushort SCANCODE_UP = 0x48;
        const ushort SCANCODE_DOWN = 0x50;
        const ushort SCANCODE_LEFT = 0x4B;
        const ushort SCANCODE_RIGHT = 0x4D;

        public void ModeEnter()
        {
            SendKey(SCANCODE_LCTRL, extended: false, press: true, release: false);
        }

        public void ModeExit()
        {
            SendKey(SCANCODE_LCTRL, extended: false, press: false, release: true);
        }

        public void TapDirection(string direction)
        {
            ushort scanCode = 0;
            switch (direction.ToUpper())
            {
                case "UP": scanCode = SCANCODE_UP; break;
                case "DOWN": scanCode = SCANCODE_DOWN; break;
                case "LEFT": scanCode = SCANCODE_LEFT; break;
                case "RIGHT": scanCode = SCANCODE_RIGHT; break;
                default: return; // ignore unknown
            }

            // A tap is a press followed by a release
            SendKey(scanCode, extended: true, press: true, release: true);
        }

        private void SendKey(ushort scanCode, bool extended, bool press, bool release)
        {
            int inputCount = (press ? 1 : 0) + (release ? 1 : 0);
            if (inputCount == 0) return;

            INPUT[] inputs = new INPUT[inputCount];
            int index = 0;

            uint baseFlags = KEYEVENTF_SCANCODE;
            if (extended) baseFlags |= KEYEVENTF_EXTENDEDKEY;

            if (press)
            {
                inputs[index++] = new INPUT
                {
                    type = INPUT_KEYBOARD,
                    U = new InputUnion
                    {
                        ki = new KEYBDINPUT
                        {
                            wScan = scanCode,
                            dwFlags = baseFlags
                        }
                    }
                };
            }

            if (release)
            {
                inputs[index++] = new INPUT
                {
                    type = INPUT_KEYBOARD,
                    U = new InputUnion
                    {
                        ki = new KEYBDINPUT
                        {
                            wScan = scanCode,
                            dwFlags = baseFlags | KEYEVENTF_KEYUP
                        }
                    }
                };
            }

            SendInput((uint)inputs.Length, inputs, INPUT.Size);
        }
    }
}
