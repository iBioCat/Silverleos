package com.ibiocat.silverfishyr.client.upload;

import com.ibiocat.silverfishyr.Silverfishyr;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicBoolean;

/// Sends a screenshot to the project site on a single key press.
///
/// The frame is grabbed exactly like vanilla F2 ([Screenshot#takeScreenshot]), so the
/// upload sees the same picture the player sees, HUD included. A copy is kept in
/// `screenshots/silverfishyr` before the network is touched: if the site is down the
/// player still has the file, and the chat line says where it is.
///
/// Uploads never block the render thread — [HttpClient#sendAsync] runs the request on
/// its own executor, and the result comes back through [Minecraft#execute].
public final class ScreenshotUploader {
	/// Where the site accepts files. Overridable for testing:
	/// `-Dsilverfishyr.shots.endpoint=http://127.0.0.1/shotdrop.php`.
	private static final String ENDPOINT_PROPERTY = "silverfishyr.shots.endpoint";
	private static final String DEFAULT_ENDPOINT = "http://46.229.212.216/shotdrop.php";

	private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

	/// One upload at a time: two frames in flight would fight for the connection and
	/// the second `busy` message is more useful than a queue nobody asked for.
	private static final AtomicBoolean BUSY = new AtomicBoolean();

	private static final HttpClient HTTP = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(10))
			.followRedirects(HttpClient.Redirect.NORMAL)
			.build();

	private static KeyMapping captureKey;

	private ScreenshotUploader() {}

	public static void initialize() {
		captureKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.silverfishyr.screenshot",
				InputConstants.Type.KEYSYM,
				GLFW.GLFW_KEY_F9,
				KeyMapping.Category.MISC));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (captureKey.consumeClick()) {
				grab(client);
			}
		});
	}

	private static void grab(Minecraft client) {
		if (!BUSY.compareAndSet(false, true)) {
			overlay(client, Component.translatable("silverfishyr.shots.busy").withStyle(ChatFormatting.YELLOW));
			return;
		}

		// `takeScreenshot` reads the main framebuffer, which must happen on the render
		// thread — a client tick is that thread.
		Screenshot.takeScreenshot(client.getMainRenderTarget(), image -> {
			byte[] png;
			Path local;
			try (NativeImage frame = image) {
				png = encode(frame);
				local = saveLocal(client, png);
			} catch (Throwable failure) {
				Silverfishyr.LOGGER.warn("Не удалось снять кадр для сайта", failure);
				BUSY.set(false);
				chat(client, Component.translatable("silverfishyr.shots.failed", describe(failure))
						.withStyle(ChatFormatting.RED));
				return;
			}

			upload(client, png, local);
		});
	}

	/// Turns the grabbed frame into PNG bytes through the game's own encoder.
	///
	/// Vanilla only exposes `writeToFile`, so the file is written to a temp path and read
	/// straight back — one extra 3 MB round trip beats a hand-rolled pixel loop that has
	/// to get the ABGR byte order right.
	private static byte[] encode(NativeImage frame) throws IOException {
		Path temp = Files.createTempFile("silverfishyr-shot-", ".png");
		try {
			frame.writeToFile(temp);
			return Files.readAllBytes(temp);
		} finally {
			Files.deleteIfExists(temp);
		}
	}

	/// Keeps the local copy next to vanilla screenshots, in its own folder.
	private static Path saveLocal(Minecraft client, byte[] png) {
		Path dir = client.gameDirectory.toPath().resolve("screenshots").resolve("silverfishyr");
		try {
			Files.createDirectories(dir);
			Path out = dir.resolve(LocalDateTime.now().format(FILE_STAMP) + ".png");
			Files.write(out, png);
			return out;
		} catch (IOException failure) {
			Silverfishyr.LOGGER.warn("Не удалось сохранить локальную копию скриншота", failure);
			return null;
		}
	}

	private static void upload(Minecraft client, byte[] png, Path local) {
		// GameProfile в этой версии — record, поэтому name(), а не getName().
		String nick = client.player != null
				? client.player.getGameProfile().name()
				: client.getUser().getName();
		String boundary = "----silverfishyr" + Long.toHexString(System.nanoTime());

		HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint()))
				.timeout(Duration.ofSeconds(45))
				.header("Content-Type", "multipart/form-data; boundary=" + boundary)
				.header("User-Agent", "Silverfishyr/" + modVersion())
				.POST(HttpRequest.BodyPublishers.ofByteArray(body(boundary, nick, png)))
				.build();

		HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
				.whenComplete((response, failure) -> {
					BUSY.set(false);
					client.execute(() -> report(client, response, failure, local));
				});
	}

	private static void report(Minecraft client, HttpResponse<String> response, Throwable failure, Path local) {
		String copy = local == null ? "—" : local.getFileName().toString();

		if (failure != null) {
			Silverfishyr.LOGGER.warn("Скриншот не ушёл на сайт", failure);
			chat(client, Component.translatable("silverfishyr.shots.offline", copy).withStyle(ChatFormatting.RED));
			return;
		}

		String payload = response.body() == null ? "" : response.body();
		if (response.statusCode() == 200 && payload.contains("\"ok\":true")) {
			Silverfishyr.LOGGER.info("Скриншот отправлен на сайт: {}", copy);
			overlay(client, Component.translatable("silverfishyr.shots.sent", copy).withStyle(ChatFormatting.GREEN));
		} else {
			Silverfishyr.LOGGER.warn("Сайт отказал в приёме: {} {}", response.statusCode(), payload);
			chat(client, Component.translatable("silverfishyr.shots.rejected",
					String.valueOf(response.statusCode()), copy).withStyle(ChatFormatting.RED));
		}
	}

	private static byte[] body(String boundary, String nick, byte[] png) {
		ByteArrayOutputStream out = new ByteArrayOutputStream(png.length + 1024);
		field(out, boundary, "nick", nick);
		field(out, boundary, "mod", modVersion());
		write(out, "--" + boundary + "\r\n");
		write(out, "Content-Disposition: form-data; name=\"shot\"; filename=\"shot.png\"\r\n");
		write(out, "Content-Type: image/png\r\n\r\n");
		out.writeBytes(png);
		write(out, "\r\n--" + boundary + "--\r\n");
		return out.toByteArray();
	}

	private static void field(ByteArrayOutputStream out, String boundary, String name, String value) {
		write(out, "--" + boundary + "\r\n");
		write(out, "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n");
		write(out, value + "\r\n");
	}

	private static void write(ByteArrayOutputStream out, String text) {
		out.writeBytes(text.getBytes(StandardCharsets.UTF_8));
	}

	private static String endpoint() {
		String override = System.getProperty(ENDPOINT_PROPERTY);
		return override == null || override.isBlank() ? DEFAULT_ENDPOINT : override;
	}

	private static String modVersion() {
		return FabricLoader.getInstance()
				.getModContainer(Silverfishyr.MOD_ID)
				.map(container -> container.getMetadata().getVersion().getFriendlyString())
				.orElse("dev");
	}

	/// Short line above the hotbar: the player sees the result without opening chat.
	private static void overlay(Minecraft client, Component message) {
		if (client.player != null) {
			client.player.sendOverlayMessage(message);
		} else {
			chat(client, message);
		}
	}

	/// Chat line for the failures that need a path or a status code.
	private static void chat(Minecraft client, Component message) {
		if (client.gui != null) {
			client.gui.getChat().addClientSystemMessage(message);
		}
		Silverfishyr.LOGGER.info(message.getString());
	}

	private static String describe(Throwable failure) {
		String text = failure.getMessage();
		return text == null || text.isBlank() ? failure.getClass().getSimpleName() : text;
	}
}
