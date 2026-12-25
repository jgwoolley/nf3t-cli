package com.yelloowstone.nf2t.cli.flowfiles;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * @author 26191568+jgwoolley@users.noreply.github.com
 */
public class FlowFileStreamResult {

	private static final String UNPACKAGE_DESCRIPTION = " For the unpackage command: ";
	private static final String PACKAGE_DESCRIPTION = " For the package command: ";

	protected static final String EXTENSION_UNPACKAGE_DESCRIPTION = "The extension of the files to read using the given FlowFile version. Other files ending with .flowfilev1, .flowfilev2, or .flowfilev3 are read using the version in their extension, and any remaining files are skipped.";

	protected static final String EXTENSION_PACKAGE_DESCRIPTION = "The extension of the created file, when the output path is a directory.";

	@JsonPropertyDescription("The file extension." + UNPACKAGE_DESCRIPTION + EXTENSION_UNPACKAGE_DESCRIPTION + PACKAGE_DESCRIPTION
			+ EXTENSION_PACKAGE_DESCRIPTION)
	@JsonProperty("extension")
	final private String extension;

	@JsonPropertyDescription("The FlowFile version: 1, 2, or 3.")
	@JsonProperty("version")
	final private int version;

	protected static final String UUID_DESCRIPTION = "Name the content files using random UUIDs. Otherwise the filename attribute is used, with a number added if that name is already taken.";

	@JsonPropertyDescription("For the unpackage command: " + UUID_DESCRIPTION)
	@JsonProperty("uuidFilenames")
	private boolean uuidFilenames;

	protected static final String INPUTPATH_UNPACKAGE_DESCRIPTION = "A FlowFileStream, a .zip or .tar.gz file containing FlowFileStreams, or a directory of any of these.";
	protected static final String INPUTPATH_PACKAGE_DESCRIPTION = "A file, or a directory of files, to use as the FlowFile content. Subdirectories are ignored.";
	@JsonPropertyDescription("The input path, represented by Java URI format." + UNPACKAGE_DESCRIPTION
			+ INPUTPATH_UNPACKAGE_DESCRIPTION + PACKAGE_DESCRIPTION + INPUTPATH_PACKAGE_DESCRIPTION)
	@JsonProperty("inputPath")
	final private Path inputPath;

	protected static final String OUTPUTPATH_UNPACKAGE_DESCRIPTION = "An existing directory to write the FlowFile content to.";
	protected static final String OUTPUTPATH_PACKAGE_DESCRIPTION = "The FlowFileStream to create, or an existing directory to create it in with the name \"data\".";

	@JsonPropertyDescription("The output path, represented by Java URI format." + UNPACKAGE_DESCRIPTION
			+ OUTPUTPATH_UNPACKAGE_DESCRIPTION + PACKAGE_DESCRIPTION + OUTPUTPATH_PACKAGE_DESCRIPTION)
	@JsonProperty("outputPath")
	private Path outputPath;

	@JsonProperty("unixTime")
	final private long unixTime;

	@JsonPropertyDescription("The errors encountered while trying to unpackage or package the file(s).")
	@JsonProperty("errors")
	final private List<FlowFileErrorResult> errors = new ArrayList<>();

	@JsonPropertyDescription("The file(s) that were successfully unpackaged or packaged.")
	@JsonProperty("outputFiles")
	final private List<FlowFileResult> outputFiles = new ArrayList<>();

	protected static final String RESULTS_PATH_DESCRIPTION = "Also write the JSON results to this file, or to results.json if it is a directory.";

	@JsonPropertyDescription(RESULTS_PATH_DESCRIPTION)
	@JsonProperty("resultsPath")
	final private Path resultsPath;

	protected static final String DEFAULT_ATTRIBUTES_DESCRIPTION = "An attribute to set on each FlowFile. The value can be a NiFi Expression that uses the other attributes.";

	@JsonPropertyDescription(DEFAULT_ATTRIBUTES_DESCRIPTION)
	@JsonProperty("defaultAttributes")
	final Map<String, String> rawAttributeExpressions;

	protected static final String KEEP_ATTRIBUTES_DESCRIPTION = "Add the default attributes to each FlowFile, such as filename, path, size, and mime.type.";

	@JsonPropertyDescription(KEEP_ATTRIBUTES_DESCRIPTION)
	@JsonProperty("keepAttributes")
	final boolean keepAttributes;

	@JsonCreator
	public FlowFileStreamResult(@JsonProperty("version") final int version, @JsonProperty("extension") String extension,
			@JsonProperty("uuidFilenames") final boolean uuidFilenames, @JsonProperty("inputPath") final Path inputPath,
			@JsonProperty("outputPath") final Path outputPath, @JsonProperty("resultsPath") Path resultsPath,
			@JsonProperty("unixTime") final long unixTime,
			@JsonProperty("defaultAttributes") Map<String, String> rawAttributeExpressions,
			@JsonProperty("keepAttributes") boolean keepAttributes) {
		this.version = version;
		this.extension = extension;
		this.uuidFilenames = uuidFilenames;
		this.inputPath = inputPath;
		this.outputPath = outputPath;
		this.resultsPath = resultsPath;
		this.unixTime = unixTime;
		this.rawAttributeExpressions = rawAttributeExpressions;
		this.keepAttributes = keepAttributes;
	}

	public int getVersion() {
		return version;
	}

	public String getExtension() {
		return extension;
	}

	public boolean isUuidFilenames() {
		return uuidFilenames;
	}

	public void setUuidFilenames(boolean uuidFilenames) {
		this.uuidFilenames = uuidFilenames;
	}

	public Path getInputPath() {
		return inputPath;
	}

	public Path getOutputPath() {
		return outputPath;
	}

	public Path getResultsPath() {
		return resultsPath;
	}

	public void setOutputPath(Path outputPath) {
		this.outputPath = outputPath;
	}

	public long getUnixTime() {
		return unixTime;
	}

	public List<FlowFileErrorResult> getErrors() {
		return errors;
	}

	public List<FlowFileResult> getOutputFiles() {
		return outputFiles;
	}

	public Map<String, String> getDefaultAttributes() {
		return rawAttributeExpressions;
	}

	public boolean isKeepAttributes() {
		return keepAttributes;
	}

}