package com.yelloowstone.nf2t.cli.flowfiles;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

import org.apache.nifi.attribute.expression.language.PreparedQuery;
import org.apache.nifi.attribute.expression.language.Query;
import org.apache.nifi.attribute.expression.language.StandardEvaluationContext;
import org.apache.nifi.util.FlowFilePackager;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

@Command(name = "package", description = { "Package files into a FlowFileStream.",
		"The results, including the attributes, are printed as JSON. The exit code is 1 if there were any errors." }, footerHeading = "%nExamples:%n", footer = {
				"  nf2t flowfiles package --in content/ --out data.flowfilev3",
				"  nf2t flowfiles package --in a.txt --out . -a 'name=$${filename}.bak'" })
public class SubCommandPackage extends AbstractFlowFilesSubCommand {
	@Option(names = { "-v", "--flowfile-version" }, paramLabel = "VERSION", description = "The FlowFile version to write: 1, 2, or 3. Version 1 can only contain one FlowFile. Default: ${DEFAULT-VALUE}.", defaultValue = "3")
	private int version;
	@Option(names = { "-e", "--extension" }, paramLabel = "EXTENSION", description = FlowFileStreamResult.EXTENSION_PACKAGE_DESCRIPTION
			+ " Default: .flowfilev followed by the FlowFile version.", defaultValue = "")
	private String extension;
	@Option(names = { "-i", "--in" }, paramLabel = "PATH", description = FlowFileStreamResult.INPUTPATH_PACKAGE_DESCRIPTION, required = true)
	private String inputOption;
	@Option(names = { "-o", "--out" }, paramLabel = "PATH", description = FlowFileStreamResult.OUTPUTPATH_PACKAGE_DESCRIPTION, required = true)
	private String outputOption;
	@Option(names = { "-r", "--results" }, paramLabel = "PATH", description = FlowFileStreamResult.RESULTS_PATH_DESCRIPTION)
	private String resultsPath;
	@Option(names = { "-a", "--attribute" }, paramLabel = "KEY=EXPRESSION", description = FlowFileStreamResult.DEFAULT_ATTRIBUTES_DESCRIPTION
			+ " Can be given more than once.")
	private Map<String, String> rawAttributeExpressions;
	@Option(names = { "-k", "--keep-attributes" }, paramLabel = "true|false", description = FlowFileStreamResult.KEEP_ATTRIBUTES_DESCRIPTION
			+ " Default: ${DEFAULT-VALUE}.", defaultValue = "true", fallbackValue = "true", arity = "0..1", negatable = true)
	private boolean keepAttributes;

	/**
	 * Lists the files to package. The output file is never one of them, as it would
	 * be read while it is being written, and grow without end.
	 */
	private static List<Path> listContentPaths(final Path inputPath, final Path outputPath) throws IOException {
		final List<Path> contentPaths = new LinkedList<>();
		final boolean outputExists = Files.exists(outputPath);

		try (final DirectoryStream<Path> paths = Files.newDirectoryStream(inputPath)) {
			for (final Path path : paths) {
				if (Files.isRegularFile(path) && !(outputExists && Files.isSameFile(path, outputPath))) {
					contentPaths.add(path);
				}
			}
		} catch (DirectoryIteratorException e) {
			throw e.getCause();
		}

		return contentPaths;
	}

	/**
	 * Generates the attributes an expression is resolved against. An expression for
	 * a default attribute (e.g. filename=${filename}.bak) sees the default value,
	 * not its own unresolved text.
	 */
	private static Map<String, String> generateExpressionContext(final String key,
			final Map<String, String> defaultAttributes, final Map<String, String> rawAttributeExpressions) {
		final Map<String, String> context = new HashMap<>(defaultAttributes);
		for (final Entry<String, String> expression : rawAttributeExpressions.entrySet()) {
			if (!expression.getKey().equals(key)) {
				context.put(expression.getKey(), expression.getValue());
			}
		}
		return context;
	}

	@Override
	public Integer call() throws Exception {
		final FlowFileStreamResult result = createResult(version, extension, false, inputOption, outputOption,
				resultsPath, rawAttributeExpressions == null ? new HashMap<>() : rawAttributeExpressions,
				keepAttributes);

		// Unpack Frequently Used Variables
		final Path inputPath = result.getInputPath();

		Path outputPath = result.getOutputPath();

		if (outputPath == null) {
			throw new IllegalArgumentException("Output Path must not be empty.");
		}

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

		if (Files.isDirectory(outputPath)) {
			outputPath = packageVersion.getDefaultName(outputPath, result.getExtension());
			result.setOutputPath(outputPath);
		}

		final SourceFile output = SourceFile.fromPath(null, outputPath);

		final List<Path> contentPaths = new LinkedList<>();
		if (Files.isRegularFile(inputPath)) {
			if (Files.exists(outputPath) && Files.isSameFile(inputPath, outputPath)) {
				errors.add(new FlowFileErrorResult(
						new IllegalArgumentException("Output path must not be the same file as the input path: " + outputPath),
						output));
				printResult(result);
				return 1;
			}
			contentPaths.add(inputPath);
		} else if (Files.isDirectory(inputPath)) {
			try {
				contentPaths.addAll(listContentPaths(inputPath, outputPath));
			} catch (IOException e) {
				result.getErrors().add(new FlowFileErrorResult(e, output));
				printResult(result);
				return 1;
			}
		} else {
			final Exception exception = new FileNotFoundException(
					"Flowfile content not found at path: " + inputPath.toAbsolutePath().toString());
			result.getErrors().add(new FlowFileErrorResult(exception, output));
			printResult(result);
			return 1;
		}

		if (version == 1 && contentPaths.size() > 1) {
			errors.add(new FlowFileErrorResult(new IllegalArgumentException(
					"FlowFileStream version 1 can only contain one FlowFile, but " + contentPaths.size()
							+ " files were found. Package one file, or use version 2 or 3."),
					source));
			printResult(result);
			return 1;
		}

		final FlowFilePackager packager = packageVersion.getPackager();

		final Map<String, PreparedQuery> attributeExpressions = new HashMap<>();

		for (final Entry<String, String> attribute : result.getDefaultAttributes().entrySet()) {
			attributeExpressions.put(attribute.getKey(), Query.prepare(attribute.getValue()));
		}

		try (OutputStream outputStream = Files.newOutputStream(outputPath)) {
			for (Path contentPath : contentPaths) {
				final SourceFile content = SourceFile.fromPath(null, contentPath);

				try {
					final long contentSize = Files.size(contentPath);
					final Map<String, String> defaultAttributes = generateDefaultAttributes(contentPath,
							contentSize);
					final Map<String, String> attributes = new HashMap<>();

					if (result.keepAttributes) {
						attributes.putAll(defaultAttributes);
					}

					for (final Entry<String, PreparedQuery> attribute : attributeExpressions.entrySet()) {
						final StandardEvaluationContext evaluationContext = new StandardEvaluationContext(
								generateExpressionContext(attribute.getKey(), defaultAttributes,
										result.getDefaultAttributes()));
						attributes.put(attribute.getKey(),
								attribute.getValue().evaluateExpressions(evaluationContext, null));
					}

					try (InputStream inputStream = Files.newInputStream(contentPath)) {
						packager.packageFlowFile(inputStream, outputStream, attributes, contentSize);

						final FlowFileResult packageResult = new FlowFileResult(output, content, attributes,
								contentSize);
						result.getOutputFiles().add(packageResult);
					}

				} catch (IOException e) {
					result.getErrors().add(new FlowFileErrorResult(e, content));
					printResult(result);
					return 1;
				}
			}
		} catch (IOException e) {
			result.getErrors().add(new FlowFileErrorResult(e, output));
			printResult(result);
			return 1;
		}

		if (printResult(result)) {
			return 1;
		}

		return 0;
	}
	
	
}
