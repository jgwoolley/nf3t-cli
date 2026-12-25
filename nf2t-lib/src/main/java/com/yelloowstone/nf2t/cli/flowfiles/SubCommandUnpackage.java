package com.yelloowstone.nf2t.cli.flowfiles;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.apache.commons.compress.archivers.ArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
import org.apache.nifi.flowfile.attributes.CoreAttributes;
import org.apache.nifi.util.FlowFileUnpackager;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

@Command(name = "unpackage", description = { "Extract the content and attributes of FlowFileStreams.",
		"The results, including the attributes, are printed as JSON. The exit code is 1 if there were any errors." }, footerHeading = "%nExamples:%n", footer = {
				"  nf2t flowfiles unpackage --in data.flowfilev3 --out content/",
				"  nf2t flowfiles unpackage --in archive.zip --out content/ -r results.json" })
public class SubCommandUnpackage extends AbstractFlowFilesSubCommand {
	@Option(names = { "-v", "--flowfile-version" }, paramLabel = "VERSION", description = "The FlowFile version of the files matching --extension: 1, 2, or 3. Default: ${DEFAULT-VALUE}.", defaultValue = "3")
	private int version;
	@Option(names = { "-e", "--extension" }, paramLabel = "EXTENSION", description = FlowFileStreamResult.EXTENSION_UNPACKAGE_DESCRIPTION
			+ " Default: ${DEFAULT-VALUE}.", defaultValue = ".pkg")
	private String extension;
	@Option(names = { "-i", "--in" }, paramLabel = "PATH", description = FlowFileStreamResult.INPUTPATH_UNPACKAGE_DESCRIPTION, required = true)
	private String inputOption;
	@Option(names = { "-o", "--out" }, paramLabel = "DIR", description = FlowFileStreamResult.OUTPUTPATH_UNPACKAGE_DESCRIPTION, required = true)
	private String outputOption;
	@Option(names = { "-u", "--uuid" }, paramLabel = "true|false", description = FlowFileStreamResult.UUID_DESCRIPTION
			+ " Default: ${DEFAULT-VALUE}.", defaultValue = "false", fallbackValue = "true", arity = "0..1")
	private boolean uuidFilenames;
	@Option(names = { "-r", "--results" }, paramLabel = "PATH", description = FlowFileStreamResult.RESULTS_PATH_DESCRIPTION)
	private String resultsPath;

	/**
	 * Generates a filename that is safe to create in the output directory. The
	 * filename attribute comes from the FlowFile, so it cannot be trusted to not
	 * contain a path such as "../../file".
	 * 
	 * @return the last element of the given filename, or null if there isn't a usable one.
	 */
	private static String toSafeFilename(final String filename) {
		if (filename == null) {
			return null;
		}

		final String name = filename.substring(Math.max(filename.lastIndexOf('/'), filename.lastIndexOf('\\')) + 1);
		if (name.trim().isEmpty() || name.equals(".") || name.equals("..")) {
			return null;
		}

		return name;
	}

	/**
	 * Renames the content to the given filename. If that name is already taken, a
	 * number is added before the file extension, so that no content is overwritten.
	 */
	private static Path renameContent(final Path contentPath, final String filename) throws IOException {
		final int extensionIndex = filename.lastIndexOf('.');
		final String prefix = extensionIndex > 0 ? filename.substring(0, extensionIndex) : filename;
		final String postfix = extensionIndex > 0 ? filename.substring(extensionIndex) : "";

		String candidate = filename;
		for (int index = 1;; index++) {
			try {
				final Path newContentPath = contentPath.resolveSibling(candidate);
				if (!contentPath.getParent().equals(newContentPath.getParent())) {
					throw new IOException("Filename is not within the output path: " + filename);
				}
				return Files.move(contentPath, newContentPath);
			} catch (FileAlreadyExistsException e) {
				candidate = prefix + "_" + index + postfix;
			} catch (InvalidPathException e) {
				throw new IOException("Filename is not valid: " + filename, e);
			}
		}
	}

	private void unpackageFlowFileInputStream(final FlowFileStreamResult result, final InputStream is,
			final SourceFile source, final FlowFilePackageVersion packageVersion) {
		final List<FlowFileResult> outputFiles = result.getOutputFiles();
		final List<FlowFileErrorResult> errors = result.getErrors();
		final FlowFileUnpackager unpackager = packageVersion.getUnpackager();

		try {
			do {
				Path contentPath = result.getOutputPath().resolve(UUID.randomUUID().toString() + ".dat");
				final Map<String, String> attributes;
				try (OutputStream out = Files.newOutputStream(contentPath)) {
					attributes = unpackager.unpackageFlowFile(is, out);
				} catch (Exception e) {
					throw new Exception("Could not unpackage " + source.getAbsolutePath(), e);
				}

				if (attributes == null) {
					Files.deleteIfExists(contentPath);
					throw new Exception("No FlowFile found in " + source.getAbsolutePath());
				}

				final String filename = result.isUuidFilenames() ? null
						: toSafeFilename(attributes.get(CoreAttributes.FILENAME.key()));
				if (filename != null) {
					try {
						contentPath = renameContent(contentPath, filename);
					} catch (IOException e) {
						// The content is kept under its UUID, and the rest of the stream can still be read.
						errors.add(new FlowFileErrorResult(e, source));
					}
				}

				outputFiles.add(new FlowFileResult(source, SourceFile.fromPath(null, contentPath), attributes,
						Files.size(contentPath)));
			} while (unpackager.hasMoreData());
		} catch (Exception e) {
			errors.add(new FlowFileErrorResult(e, source));
		}
	}

	private void unpackageInputStreamZip(final FlowFileStreamResult result, final InputStream is,
			final SourceFile source) {
		final List<FlowFileErrorResult> errors = result.getErrors();
		try (ZipInputStream zipIs = new ZipInputStream(is)) {
			ZipEntry entry;
			while ((entry = zipIs.getNextEntry()) != null) {
				final String newAbsolutePath = entry.getName();
				final String newFilename = new File(entry.getName()).getName();
				unpackageInputStream(result, zipIs,
						new SourceFile(source, newAbsolutePath, newFilename, entry.getSize()));
			}
		} catch (Exception e) {
			errors.add(new FlowFileErrorResult(e, source));
		}
	}

	private void unpackageInputStreamGzip(final FlowFileStreamResult result, final InputStream is,
			final SourceFile source) {
		final List<FlowFileErrorResult> errors = result.getErrors();

		try (final GzipCompressorInputStream gzipInputStream = new GzipCompressorInputStream(is);
				final TarArchiveInputStream tarInputStream = new TarArchiveInputStream(gzipInputStream);) {
			ArchiveEntry entry;
			while ((entry = tarInputStream.getNextEntry()) != null) {
				if (entry.isDirectory()) {
					byte[] buffer = new byte[1024];
					while (tarInputStream.read(buffer) > 0) {

					}
				} else {
					final String newAbsolutePath = entry.getName();
					final String newFilename = new File(entry.getName()).getName();
					unpackageInputStream(result, tarInputStream,
							new SourceFile(source, newAbsolutePath, newFilename, entry.getSize()));
				}

			}

		} catch (Exception e) {
			errors.add(new FlowFileErrorResult(e, source));
		}
	}

	private void unpackageInputStream(final FlowFileStreamResult result, final InputStream is,
			final SourceFile source) {
		final List<FlowFileErrorResult> errors = result.getErrors();
		final String absolutePath = source.getAbsolutePath();

		if (absolutePath == null) {
			errors.add(new FlowFileErrorResult(new NullPointerException("Given Absolute Path was null."), source));
			return;
		}

		if (absolutePath.endsWith(".zip")) {
			unpackageInputStreamZip(result, is, source);
			return;
		}

		if (absolutePath.endsWith(".tar.gz")) {
			unpackageInputStreamGzip(result, is, source);
			return;
		}

		if (absolutePath.endsWith(result.getExtension())) {
			final FlowFilePackageVersion packageVersion = this.getPackageVersions().get(result.getVersion());
			unpackageFlowFileInputStream(result, is, source, packageVersion);
			return;
		}

		for (int version = 1; version <= 3; version++) {
			final FlowFilePackageVersion packageVersion = this.getPackageVersions().get(version);
			if (absolutePath.endsWith(packageVersion.getFileExtension())) {
				unpackageFlowFileInputStream(result, is, source, packageVersion);
				return;
			}
		}
	}

	@Override
	public Integer call() throws Exception {
		final FlowFileStreamResult result = createResult(version, extension, uuidFilenames, inputOption, outputOption,
				resultsPath, new HashMap<>(), true);

		// Unpack Frequently Used Variables
		final Path inputPath = result.getInputPath();
		final Path outputPath = result.getOutputPath();
		final List<FlowFileErrorResult> errors = result.getErrors();

		final SourceFile source = SourceFile.fromPath(null, inputPath);

		// Get Packager For Current Version
		final FlowFilePackageVersion packageVersion = getPackageVersion(version);
		if (packageVersion == null) {
			errors.add(
					new FlowFileErrorResult(new Exception("Bad FlowFile Package Version Given: " + version), source));
			printResult(result);
			return 1;
		}

		if (outputPath == null || !Files.isDirectory(outputPath)) {
			final Exception exception = new FileNotFoundException(
					"Output path not found: " + (outputPath == null ? outputOption : outputPath.toAbsolutePath()));
			errors.add(new FlowFileErrorResult(exception, source));
		} else {
			if (Files.isDirectory(inputPath)) {
				try (final Stream<Path> files = Files.list(inputPath)) {
					files.filter(Files::isRegularFile).forEach(x -> {
						final SourceFile newSource = SourceFile.fromPath(null, x);
						try (final InputStream is = Files.newInputStream(x)) {
							unpackageInputStream(result, is, newSource);
						} catch (IOException e) {
							errors.add(new FlowFileErrorResult(e, newSource));
						}
					});
				} catch (IOException e) {
					errors.add(new FlowFileErrorResult(e, source));
				}
			} else if (Files.isRegularFile(inputPath)) {
				try (final InputStream is = Files.newInputStream(inputPath)) {
					unpackageInputStream(result, is, source);
				} catch (IOException e) {
					errors.add(new FlowFileErrorResult(e, source));
				}
			} else {
				final Exception exception = new FileNotFoundException(
						"Input path not found: " + inputPath.toAbsolutePath().toString());
				errors.add(new FlowFileErrorResult(exception, source));
			}
		}

		if (printResult(result)) {
			return 1;
		}

		return errors.isEmpty() ? 0 : 1;
	}

}
