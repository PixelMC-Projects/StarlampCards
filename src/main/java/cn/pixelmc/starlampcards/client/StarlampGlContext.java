/* SPDX-License-Identifier: Apache-2.0 */
package cn.pixelmc.starlampcards.client;

import static org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR;
import static org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR;
import static org.lwjgl.glfw.GLFW.GLFW_FALSE;
import static org.lwjgl.glfw.GLFW.GLFW_FOCUSED;
import static org.lwjgl.glfw.GLFW.GLFW_FOCUS_ON_SHOW;
import static org.lwjgl.glfw.GLFW.GLFW_OPENGL_CORE_PROFILE;
import static org.lwjgl.glfw.GLFW.GLFW_OPENGL_PROFILE;
import static org.lwjgl.glfw.GLFW.GLFW_VISIBLE;
import static org.lwjgl.glfw.GLFW.glfwCreateWindow;
import static org.lwjgl.glfw.GLFW.glfwDefaultWindowHints;
import static org.lwjgl.glfw.GLFW.glfwDestroyWindow;
import static org.lwjgl.glfw.GLFW.glfwGetCurrentContext;
import static org.lwjgl.glfw.GLFW.glfwMakeContextCurrent;
import static org.lwjgl.glfw.GLFW.glfwWindowHint;
import static org.lwjgl.opengl.GL11.glFinish;
import static org.lwjgl.opengl.GL11.glFlush;
import static org.lwjgl.opengl.GL32.GL_SYNC_GPU_COMMANDS_COMPLETE;
import static org.lwjgl.opengl.GL32.GL_TIMEOUT_IGNORED;
import static org.lwjgl.opengl.GL32.glDeleteSync;
import static org.lwjgl.opengl.GL32.glFenceSync;
import static org.lwjgl.opengl.GL32.glWaitSync;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;

/**
 * Isolated hidden GLFW OpenGL 3.2 Core context sharing texture storage and GPU sync fences with
 * Minecraft's main window, modeled after PixelMC-Hub's HubGlContext. Keeps all Skija GL state
 * completely separated from Minecraft's GlStateManager, Iris/shader pipelines, and PixelMC-Hub.
 */
final class StarlampGlContext implements AutoCloseable {
    private static volatile long activeIsolatedWindow = 0L;

    private final long gameWindow;
    private final Thread owner = Thread.currentThread();
    private long window;
    private GLCapabilities capabilities;
    private GLCapabilities gameCapabilities;
    private boolean entered;

    StarlampGlContext(long gameWindow) {
        if (gameWindow == 0L) {
            throw new IllegalStateException("Cannot create Starlamp GPU context without game GL");
        }
        this.gameWindow = gameWindow;
        requireGame();
        this.gameCapabilities = GL.getCapabilities();
        if (this.gameCapabilities == null || !this.gameCapabilities.OpenGL32) {
            throw new IllegalStateException("Minecraft GL context lacks OpenGL 3.2 support");
        }
        try {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_FOCUSED, GLFW_FALSE);
            glfwWindowHint(GLFW_FOCUS_ON_SHOW, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 2);
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
            window = glfwCreateWindow(1, 1, "StarlampCards GPU", 0L, gameWindow);
            if (window == 0L) {
                throw new IllegalStateException("Cannot create an isolated Starlamp GPU context");
            }
            glfwMakeContextCurrent(window);
            capabilities = GL.createCapabilities();
            if (capabilities == null || !capabilities.OpenGL32) {
                throw new IllegalStateException("Isolated Starlamp GPU context lacks OpenGL 3.2");
            }
        } catch (Throwable failure) {
            glfwMakeContextCurrent(gameWindow);
            GL.setCapabilities(gameCapabilities);
            if (window != 0L) {
                glfwDestroyWindow(window);
                window = 0L;
            }
            capabilities = null;
            throw failure;
        } finally {
            glfwMakeContextCurrent(gameWindow);
            GL.setCapabilities(gameCapabilities);
            glfwDefaultWindowHints();
        }
    }

    /** Returns true iff the current thread is currently executing inside an isolated context. */
    static boolean isIsolatedContextCurrent() {
        long active = activeIsolatedWindow;
        return active != 0L && glfwGetCurrentContext() == active;
    }

    long gameWindow() {
        return gameWindow;
    }

    boolean isEntered() {
        return entered;
    }

    private void requireGame() {
        if (Thread.currentThread() != owner || glfwGetCurrentContext() != gameWindow) {
            throw new IllegalStateException(
                    "Starlamp GPU handoff requires the original game render context");
        }
    }

    void enter() {
        requireGame();
        if (entered || window == 0L) {
            throw new IllegalStateException("Starlamp GPU context unavailable or already entered");
        }
        gameCapabilities = GL.getCapabilities();
        long fence = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        if (fence == 0L) {
            throw new IllegalStateException("Cannot synchronize game GL commands before Skija");
        }
        glFlush();
        try {
            glfwMakeContextCurrent(window);
            GL.setCapabilities(capabilities);
            glWaitSync(fence, 0, GL_TIMEOUT_IGNORED);
            entered = true;
            activeIsolatedWindow = window;
        } finally {
            glDeleteSync(fence);
            if (!entered) {
                activeIsolatedWindow = 0L;
                glfwMakeContextCurrent(gameWindow);
                GL.setCapabilities(gameCapabilities);
            }
        }
    }

    void leave() {
        if (!entered) {
            return;
        }
        if (Thread.currentThread() != owner || glfwGetCurrentContext() != window) {
            throw new IllegalStateException("Starlamp GPU handoff is on the wrong context");
        }
        long fence = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        if (fence == 0L) {
            // Ensure completed rendering is visible even if fence creation fails.
            try {
                glFinish();
            } finally {
                restoreGame();
            }
            throw new IllegalStateException("Cannot synchronize the completed Starlamp GPU frame");
        }
        glFlush();
        restoreGame();
        try {
            glWaitSync(fence, 0, GL_TIMEOUT_IGNORED);
        } finally {
            glDeleteSync(fence);
        }
    }

    private void restoreGame() {
        activeIsolatedWindow = 0L;
        glfwMakeContextCurrent(gameWindow);
        GL.setCapabilities(gameCapabilities);
        entered = false;
    }

    @Override
    public void close() {
        if (window == 0L) {
            return;
        }
        if (entered) {
            leave();
        }
        requireGame();
        glfwDestroyWindow(window);
        window = 0L;
        capabilities = null;
    }
}
