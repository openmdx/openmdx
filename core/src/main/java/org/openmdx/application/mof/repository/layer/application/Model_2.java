/*
 * ====================================================================
 * Project:     openMDX, http://www.openmdx.org/
 * Description: model1 application plugin
 * Owner:       the original authors.
 * ====================================================================
 *
 * This software is published under the BSD license as listed below.
 * 
 * Redistribution and use in source and binary forms, with or
 * without modification, are permitted provided that the following
 * conditions are met:
 * 
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 * 
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in
 *   the documentation and/or other materials provided with the
 *   distribution.
 * 
 * * Neither the name of the openMDX team nor the names of its
 *   contributors may be used to endorse or promote products derived
 *   from this software without specific prior written permission.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND
 * CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES,
 * INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF
 * MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS
 * BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED
 * TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON
 * ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY
 * OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * 
 * ------------------
 * 
 * This product includes software developed by other organizations as
 * listed in the NOTICE file.
 */
package org.openmdx.application.mof.repository.layer.application;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipOutputStream;
#if JAVA_8
import javax.resource.ResourceException;
import javax.resource.cci.IndexedRecord;
import javax.resource.cci.Interaction;
import javax.resource.cci.MappedRecord;
import javax.resource.spi.IllegalStateException;
#else
import jakarta.resource.ResourceException;
import jakarta.resource.cci.IndexedRecord;
import jakarta.resource.cci.Interaction;
import jakarta.resource.cci.MappedRecord;
import jakarta.resource.spi.IllegalStateException;
#endif

import org.openmdx.application.mof.cci.ModelExceptions;
import org.openmdx.application.mof.mapping.cci.Mapper_1_0;
import org.openmdx.application.mof.mapping.cci.Mapper_1_1;
import org.openmdx.application.mof.mapping.spi.MapperFactory_1;
import org.openmdx.application.mof.mapping.spi.ModelExportFormat;
import org.openmdx.application.mof.repository.accessor.ModelBuilder_1;
import org.openmdx.application.mof.repository.utils.ModelUtils;
import org.openmdx.base.dataprovider.cci.Channel;
import org.openmdx.base.dataprovider.cci.DataproviderRequestProcessor;
import org.openmdx.base.exception.ServiceException;
import org.openmdx.base.mof.cci.AggregationKind;
import org.openmdx.base.mof.cci.Model_1_0;
import org.openmdx.base.mof.repository.cci.ClassifierRecord;
import org.openmdx.base.mof.repository.cci.ElementRecord;
import org.openmdx.base.mof.repository.cci.FeatureRecord;
import org.openmdx.base.mof.repository.cci.NamespaceRecord;
import org.openmdx.base.mof.repository.cci.OperationRecord;
import org.openmdx.base.mof.repository.cci.ReferenceRecord;
import org.openmdx.base.mof.repository.spi.NamespaceRecords;
import org.openmdx.base.naming.Path;
import org.openmdx.base.query.IsInCondition;
import org.openmdx.base.query.Quantifier;
import org.openmdx.base.resource.Records;
import org.openmdx.base.resource.spi.ResourceExceptions;
import org.openmdx.base.resource.spi.RestInteractionSpec;
import org.openmdx.base.rest.cci.MessageRecord;
import org.openmdx.base.rest.cci.ObjectRecord;
import org.openmdx.base.rest.cci.QueryRecord;
import org.openmdx.base.rest.cci.RequestRecord;
import org.openmdx.base.rest.cci.RestConnection;
import org.openmdx.base.rest.cci.ResultRecord;
import org.openmdx.base.rest.spi.AbstractRestInteraction;
import org.openmdx.base.rest.spi.AbstractRestPort;
import org.openmdx.kernel.exception.BasicException;
import org.openmdx.kernel.log.SysLog;

/**
 * The MOF repository's application plug-in
 */
public class Model_2 extends AbstractRestPort {

    private boolean importing = false;

    private String openmdxjdoMetadataDirectory; 
    
    protected static final Path PROVIDER_ROOT_PATH = new Path("xri://@openmdx*org.omg.model1/provider/Mof");

    protected static final List<String> DEFAULT_FORMAT = Collections.singletonList(ModelExportFormat.XMI1.getId());

    @Override
    public Interaction getInteraction(
        final RestConnection connection
    ) throws ResourceException {
        return new RestInteraction(connection);
    }
                    
	/**
	 * @return the openmdxjdoMetadataDirectory
	 */
	public String getOpenmdxjdoMetadataDirectory() {
		return this.openmdxjdoMetadataDirectory;
	}

	/**
	 * @param openmdxjdoMetadataDirectory the openmdxjdoMetadataDirectory to set
	 */
	public void setOpenmdxjdoMetadataDirectory(
		final String openmdxjdoMetadataDirectory
	) {
		this.openmdxjdoMetadataDirectory = openmdxjdoMetadataDirectory;
	}

	protected void assertImporting(
		final RequestRecord request
	) throws ResourceException {
	    if(!this.importing) {
	    	throw ResourceExceptions.initHolder(
	    		new IllegalStateException(
    				"repository not in import state. Call beginImport() before importing elements",
    				BasicException.newEmbeddedExceptionStack(
			            BasicException.Code.DEFAULT_DOMAIN,
			            BasicException.Code.ILLEGAL_STATE, 
			            new BasicException.Parameter("request", request)
			        )
			    )
	        );
	    }
	}

	
	//------------------------------------------------------------------------
	// Class RestInteraction
	//------------------------------------------------------------------------
	
	/**
	 * This class provides The plug-in specific REST interaction implementation.
	 */
    #if JAVA_8 #else @SuppressWarnings("unchecked") #endif
    protected class RestInteraction extends AbstractRestInteraction {

    	/**
    	 * Constructor
    	 */
        protected RestInteraction(
			final RestConnection connection
		) throws ResourceException {
			super(connection, newDelegateInteraction(connection));
		}

	    private String getReferenceName(
	        final RequestRecord request
	    ){
	        final Path path = request.getResourceIdentifier();    
	        return (
	            path.isContainerPath() ? path : path.getParent()
	        ).getLastSegment().toClassicRepresentation();
	    }

	    private boolean isClassifier(
	    	final ObjectRecord object
	    ){
	    	return isInstanceOf(object, ClassifierRecord.class);
	    }

	    private boolean isFeature(
	    	final ObjectRecord object
	    ){
	    	return isInstanceOf(object, FeatureRecord.class);
	    }

	    private boolean isOperation(
	    	final ObjectRecord object
	    ){
	    	return isInstanceOf(object, OperationRecord.class);
	    }
	    
	    private boolean isElement(
	    	final ObjectRecord object
	    ){
	    	return isInstanceOf(object, ElementRecord.class);
	    }
	    
	    private boolean isReference(
	    	final ObjectRecord object
	    ){
	    	return isInstanceOf(object, ReferenceRecord.class);
	    }

	    private boolean isInstanceOf(
	    	final ObjectRecord object,
	    	final Class<? extends ElementRecord> type
	    ){
	        return type.isInstance(object.getValue());
	    }

		#if JAVA_8 #else @SuppressWarnings("rawtypes") #endif
        private void addToSet(
	    	final ObjectRecord object,
	    	final String feature,
	    	final Object element
	    ) throws ResourceException{
	    	final List set = (List<?>) object.getValue().get(feature);
	    	if(set == null) {
	    		object.getValue().put(
	    			feature,
	    			toIndexedRecordSet(Collections.singleton(element))
	    		);
	    	} else if(!set.contains(element)) {
	    		set.add(element);
	    	}
	    }
	    
	    private void completeElements(
	        final Map<Path,ObjectRecord> elements
	    ) throws ResourceException { 
	    	final long startedAt = System.currentTimeMillis();

	        final Map<Path,ObjectRecord> classifiers = new HashMap<>();
	        for(final ObjectRecord element : elements.values()){
	            // collect classifier
	            if(isClassifier(element)) {
	                classifiers.put(
                		element.getResourceIdentifier(),
	                    element
	                );
	            }
	            // qualified name
	            element.getValue().put(
	                "qualifiedName",
	                element.getResourceIdentifier().getLastSegment().toClassicRepresentation()
	            );
	        }

	        // allSupertype
	        for(ObjectRecord classifier : elements.values()){
	            if(isClassifier(classifier)) {
	                classifier.getValue().put(
	                    "allSupertype",
	                    this.getAllSupertype(
	                        classifier,
	                        elements
	                    )
	                );
	            }
	        }

	        // subtype
	        this.setSubtype(
	            classifiers
	        );

	        // allSubtype
	        for(ObjectRecord classifier : elements.values()){
	        	if(isClassifier(classifier)) {
	                classifier.getValue().put(
	                    "allSubtype",
	                    this.getAllSubtype(
	                        classifier,
	                        elements
	                    )
	                );
	            }
	        }

	        // content
	        this.setContent(
	            elements
	        );

	        // feature
	        for(ObjectRecord classifier : elements.values()) {
	            if(isClassifier(classifier)) { 
	            	classifier.getValue().put(
	                    "feature",
	                    this.getFeatures(
	                        classifier,
	                        elements
	                    )
	                );
	            }
	        }

	        // compositeReference
	        this.setCompositeReference(
	            classifiers,
	            elements
	        );

	        final long executionTime = System.currentTimeMillis() - startedAt;
	        SysLog.detail("recalculated " + elements.size() + " in " + executionTime + " ms");
	    }

	    private List<ObjectRecord> getNamespaceContent(
	        final Path namespace
	    ) throws ResourceException {
	        final Channel channel = newDataproviderRequestProcessor();
	        final QueryRecord query = channel.newQueryRecordWithFilter(namespace.getParent());
	        query.getQueryFilter().getCondition().add(
	        	new IsInCondition(
        			Quantifier.THERE_EXISTS,
        			"container",
        			true,
        			namespace
	        	)
	        );
	        return channel.addFindRequest(query);
	    }

		protected Channel newDataproviderRequestProcessor(
		) throws ResourceException {
			return new DataproviderRequestProcessor(
	            getPrincipalChain(),
	            Model_2.this.getDelegate()
	        );
		}

	    #if JAVA_8 #else @SuppressWarnings("rawtypes") #endif
	    private IndexedRecord getNamespaceContentAsPaths(
	        final Path namespace
	    ) throws ResourceException {
	        final List<ObjectRecord> content = this.getNamespaceContent(
	            namespace
	        );
	        final List<Path> contentAsPaths = new ArrayList<>();
	        for(final ObjectRecord object : content) {
	            contentAsPaths.add(object.getResourceIdentifier());
	        }
	        return toIndexedRecordSet(contentAsPaths);
	    }

	    /**
	     * Gets all direct and indirect supertypes for a given Classifier
	     */
		#if JAVA_8 #else @SuppressWarnings("rawtypes") #endif
	    private IndexedRecord getAllSupertype(
	        final ObjectRecord classifier,
	        final Map<Path,ObjectRecord> elements
	    ) throws ResourceException {
	        final Set<Path> allSupertype = new TreeSet<>();
	        final List<Path> supertypes = (List<Path>) classifier.getValue().get("supertype");
	        if(supertypes != null){
	        	for(final Path supertypeId : supertypes) {
		        	final ObjectRecord supertype = elements.get(supertypeId);
		            if(supertype == null) {
		            	throw ResourceExceptions.initHolder(
		            		new ResourceException(
	    	                    "supertype not found in set of loaded models (HINT: probably not configured as 'modelPackage')",
		            			BasicException.newEmbeddedExceptionStack(	
				                    BasicException.Code.DEFAULT_DOMAIN,
				                    BasicException.Code.ASSERTION_FAILURE, 
				                    new BasicException.Parameter("classifier", classifier.getResourceIdentifier()),
				                    new BasicException.Parameter("supertype", supertypeId)
				                )
				            )
		                );
		            }
		            allSupertype.addAll(
		                this.getAllSupertype(
		                    supertype,
		                    elements
		                )
		            );
	        	}
	        }
	        allSupertype.add(classifier.getResourceIdentifier());
	        return toIndexedRecordSet(allSupertype);
	    }

	    /**
	     * Set feature 'subtype' of classifiers
	     */
	    private void setSubtype(
	        final Map<Path,ObjectRecord> classifiers
	    ) throws ResourceException {    
	        // clear feature subtype
	        for(ObjectRecord classifier : classifiers.values()) {
	        	final List<Path> subtypeIds = (List<Path>) classifier.getValue().get("subtype");
	        	if(subtypeIds != null) {
	        		subtypeIds.clear();
	        	}
	        }
	        // recalc subtype
	        for(ObjectRecord classifier : classifiers.values()) {
	        	final List<Path> supertypes = (List<Path>) classifier.getValue().get("supertype");
	            if(supertypes != null){
	            	for(final Path supertypeId : supertypes){
					    final ObjectRecord supertype = classifiers.get(supertypeId);
					    if(supertype == null) {
					        SysLog.error("supertype " + supertypeId + " of classifier " + classifier.getResourceIdentifier() + " not found in repository");
					    } else {
					    	addToSet(supertype, "subtype", classifier.getResourceIdentifier());
					    }
	            	}
				}
		    	addToSet(classifier, "subtype", classifier.getResourceIdentifier());
	        }
        }
	        

	    /**
	     * Set feature 'content' of namespaces
	     */
	    private void setContent(
	        final Map<Path,ObjectRecord> elements
	    ){
	        clearContentOfNamespaces(elements);
	        calculateContentOfNamespaces(elements);
	        sortContentOfNamespaces(elements);

	    }

        /**
         * This method just sorts the namespaces' content by XRI.
		 * TODO: sort content by order as defined in model.
         */
        private void sortContentOfNamespaces(
			final Map<Path, ObjectRecord> elements
		) {
            for(ObjectRecord elementHolder : elements.values()){
                final ElementRecord element = (ElementRecord) elementHolder.getValue();
                if(element instanceof NamespaceRecord) {
                    final NamespaceRecord namespace = (NamespaceRecord) element;
                    NamespaceRecords.sortContent(namespace, null);
                }
            }
        }

        private void calculateContentOfNamespaces(
			final Map<Path, ObjectRecord> elements
		){
            for(ObjectRecord elementHolder : elements.values()) {
                final ElementRecord element = (ElementRecord) elementHolder.getValue();
	        	final Path containerId = element.getContainer();
	            if(containerId != null) {
	                final ObjectRecord containerHolder = elements.get(containerId);
	                if(containerHolder == null) {
	                    SysLog.error("Container " + containerId + " of element " + elementHolder.getResourceIdentifier() + " not found in repository");
	                } else { 
	                    final NamespaceRecord namespace = (NamespaceRecord) containerHolder.getValue();
	                    namespace.getContent().add(elementHolder.getResourceIdentifier());
	                }
	            }      
	        }
        }

        private void clearContentOfNamespaces(
			final Map<Path, ObjectRecord> elements
		) {
            for(ObjectRecord elementHolder : elements.values()){
	        	final ElementRecord element = (ElementRecord) elementHolder.getValue();
	        	if(element instanceof NamespaceRecord) {
	        	    ((NamespaceRecord)element).getContent().clear();
	        	}
	        }
        }

	    /**
	     * When object is of type ModelClass completes the features allOperations,
	     * allAttributes and allReferences. Precondition: allSupertype and content
	     * must be set.
	     */
		#if JAVA_8 #else @SuppressWarnings("rawtypes") #endif
	    private IndexedRecord getFeatures(
    		final ObjectRecord classifier,
	        final Map<Path,ObjectRecord> elements
	    ) throws ResourceException {
	        final Set<Path> features = new TreeSet<>();
	        final List<?> supertypeIds = (List<?>) classifier.getValue().get("allSupertype");
	        for(Object supertypeId : supertypeIds){
	        	final ObjectRecord supertype = elements.get(supertypeId);
	        	final List<?> featureIds = (List<?>) supertype.getValue().get("content");
	            if(featureIds != null) { // TODO necessary?
		            for(Object featureId : featureIds) {
		            	final Path featurePath = (Path) featureId;
		                final ObjectRecord feature = elements.get(featurePath);
		                if(isFeature(feature)) {
		                	features.add(featurePath);
		                }
		            }
	            }
	        }
	        return toIndexedRecordSet(features);
	    }

	    /** 
	     * Sets the 'allSubtype' attribute of modelElement. Requires that the
	     * 'subtype' attribute is available.
	     */
		#if JAVA_8 #else @SuppressWarnings("rawtypes") #endif
	    private IndexedRecord getAllSubtype(
	        final ObjectRecord classifier,
	        final Map<Path,ObjectRecord> elements
	    ) throws ResourceException {
	        Set<Path> allSubtypes = new TreeSet<>();
	        List<?> subytpeIds = (List<?>) classifier.getValue().get("subtype");
	        for(Object subtypeId : subytpeIds){
	        	ObjectRecord subtype = elements.get(subtypeId);
	            // classifier is member of its subtypes
	            if(subtype != classifier) {
	                allSubtypes.addAll(
	                    this.getAllSubtype(
	                        subtype,
	                        elements
	                    )
	                );
	            }
	        }
	        allSubtypes.add(
        		classifier.getResourceIdentifier()	
	        ); 
	        return toIndexedRecordSet(allSubtypes);
	    }

	    /**
	     * set feature 'compositeReference' of classifiers
	     */
	    private void setCompositeReference(
	        final Map<Path,ObjectRecord> classifiers,
	        final Map<Path,ObjectRecord> elements
	    ){
	        // set 'compositeReference' of all referenced classes with composite aggregation
	        for(final ObjectRecord reference : elements.values()) {
	            if(isReference(reference)) {
	            	final ObjectRecord type = classifiers.get(
	                    reference.getValue().get("type")
	                );
	                if(type == null) {
	                    SysLog.error("type " + reference.getValue().get("type") + " of reference " + reference.getResourceIdentifier() + " is not found in repository");
	                } else {
	                    final ObjectRecord referencedEnd = elements.get(
	                        reference.getValue().get("referencedEnd")
	                    );
	                    if(referencedEnd == null) {
	                        SysLog.error("association end " + reference.getValue().get("referencedEnd") + " of reference " + reference.getResourceIdentifier() + " is not found in repository");
	                    }
	                    else {
	                        if(AggregationKind.COMPOSITE.equals(referencedEnd.getValue().get("aggregation"))) {
	                            type.getValue().put(
	                                "compositeReference",
	                                reference.getResourceIdentifier()
	                            );
	                            // set 'compositeReference' for all subtypes of type
	                            final List<?> subtypeIds = (List<?>) type.getValue().get("allSubtype");
	                            for(final Object subtypeId : subtypeIds) {
	                                final ObjectRecord subtype = classifiers.get(subtypeId);
									subtype.getValue().put("compositeReference",
									    reference.getResourceIdentifier()
									);
	                            }
	                        }
	                    }
	                }        
	            }
	        }
	    }

        /**
         * complete derived attributes
         */
        void completeObject(
            final QueryRecord request,
            final ObjectRecord object
        ) throws ResourceException {
            // calculate derived attributes only if attributes have to be returned
            // and if it is a class of org:omg:model1
            if(isElement(object)) {
                // Reference.referencedEndIsNavigable
                if(isReference(object)){
                    final Channel channel = newDataproviderRequestProcessor();
                    ObjectRecord referencedEnd = channel.addGetRequest((Path)object.getValue().get("referencedEnd"));
                    object.getValue().put(
                        "referencedEndIsNavigable",
                        referencedEnd.getValue().get("isNavigable")
					);
                }
                // Operation.parameter
                if(isOperation(object)) {
                	object.getValue().put(
                        "parameter",
                        this.getNamespaceContentAsPaths(
                            object.getResourceIdentifier()
                        )
                    );
                }
            }
        }

		private List<String> getSubtype(
			final String ofType
		) throws ResourceException {
			try {
				return ModelUtils.getsubtype(ofType);
			} catch (ServiceException e) {
				throw ResourceExceptions.toResourceException(e);
			}
		}			
		
        void completeReply(
            final QueryRecord request,
            final ResultRecord reply
        ) throws ResourceException {
        	final List<ObjectRecord> objects = reply;
            for(final ObjectRecord object : objects) {
                this.completeObject(
				    request,
				    object
				);
            }
            reply.setHasMore(false);
            reply.setTotal(objects.size());    
        }
    
        @Override
        public boolean get(
            final RestInteractionSpec ispec,
            final QueryRecord input,
            final ResultRecord output
        ) throws ResourceException {
            Path accessPath = input.getResourceIdentifier();
            // get ModelElement by 'content' reference
            if("content".equals(getReferenceName(input))) {
            	final QueryRecord query = newQuery(
            		accessPath.getPrefix(accessPath.size()-3).getChild(accessPath.getLastSegment().toClassicRepresentation())
            	);
                if(!(super.get(
                    ispec,
                    query,
                    output
                ) && ((ObjectRecord)output.get(0)).getValue().get("container").equals(
				        accessPath.getPrefix(accessPath.size()-2)
				    ))
				) {
				    throw ResourceExceptions.initHolder(
				    	new ResourceException(
			    			"no such member",
			    			BasicException.newEmbeddedExceptionStack(
						        BasicException.Code.DEFAULT_DOMAIN,
						        BasicException.Code.NOT_FOUND, 
						        new BasicException.Parameter(BasicException.Parameter.XRI, accessPath)
						    )
					     )
				    );
				}
            }
            // non-derived access
            else {
                super.get(
                    ispec,
                    input,
                    output
                );
            }
            if(!output.isEmpty()) {
                ((ObjectRecord)output.get(0)).setResourceIdentifier(accessPath);
                this.completeReply(
                    input,
                    output
                );
            }
            return true;
        }

        @Override
        public boolean find(
            final RestInteractionSpec ispec,
            final QueryRecord input,
            final ResultRecord output
        ) throws ResourceException {
            final String referenceName = getReferenceName(input);
			if("namespaceContent".equals(referenceName)) {
            	//
                // namespaceContent
            	//
            	output.addAll(
			        this.getNamespaceContent(
			            input.getResourceIdentifier().getParent()
			        )
				);
            } else {
            	//
            	// non-derived references
                // 
                super.find(
                    ispec, 
                    input, 
                    output
                );
            }
			completeReply(input, output);
			return true;
        }
    
		@Override
		protected boolean update(
			final RestInteractionSpec ispec,
			final ObjectRecord input,
			final ResultRecord output
		) throws ResourceException {
			assertImporting(input);
			return super.update(ispec, input, output);
		}

		@Override
		protected boolean create(
			final RestInteractionSpec ispec,
			final ObjectRecord input,
			final ResultRecord output
		) throws ResourceException {
			assertImporting(input);
			return super.create(ispec, input, output);
		}

		@Override
		protected boolean invoke(
            final RestInteractionSpec ispec,
            final MessageRecord input,
            final MessageRecord output
        ) throws ResourceException {
            final String operationName = input.getTarget().getLastSegment().toClassicRepresentation();
            return 
            	"lookupElement".equals(operationName) ? invokeLookupElement(input, output) :
            	"resolveQualifiedName".equals(operationName) ? invokeResolveQualifiedName(input, output) :
            	"findElementsByType".equals(operationName) ? invokeFindElementsByType(input, output) :
            	"externalizeClassifier".equals(operationName) ? invokeExternalizeClassifier(input, output) :
            	"externalizePackage".equals(operationName) ? invokeExternalizePackage(input, output) :
            	"beginImport".equals(operationName) ? invokeBeginImport(input, output) :
            	"endImport".equals(operationName) ? invokeEndImport(input, output) : 
            	failForUnknownOperation(input);
		}

		private boolean failForUnknownOperation(
			final MessageRecord input
		) throws ResourceException {
			final String operation = input.getTarget().getLastSegment().toClassicRepresentation();
			throw ResourceExceptions.initHolder(
        		new ResourceException(
                    "unknown operation",
    				BasicException.newEmbeddedExceptionStack(
                        BasicException.Code.DEFAULT_DOMAIN,
                        BasicException.Code.ASSERTION_FAILURE, 
                        new BasicException.Parameter(BasicException.Parameter.XRI, input.getResourceIdentifier()),
                        new BasicException.Parameter("target", input.getTarget()),
                        new BasicException.Parameter("id", input.getMessageId()),
                        new BasicException.Parameter("operation", operation)
                    )
                )
            );
		}

		/**
		 * Recalculate all derived attributes and update repository
		 */
        private boolean invokeEndImport(
			final MessageRecord input,
			final MessageRecord output
		) throws ResourceException {
			final Channel channel = new DataproviderRequestProcessor(
			    null, // header,
			    Model_2.this.getDelegate()
			);
			// get full repository content ...
			final List<ObjectRecord> segments = channel.addFindRequest(
			    PROVIDER_ROOT_PATH.getChild("segment")
			);
			final Map<Path,ObjectRecord> completedElements = new HashMap<>();
			for(final ObjectRecord segment : segments) {
			    final List<ObjectRecord> elements = channel.addFindRequest(
			        segment.getResourceIdentifier().getChild("element")
			    );
			    for(final ObjectRecord element : elements) {
			        completedElements.put(
			            element.getResourceIdentifier(),
			            element
			        );
			    }
			}
			// ... complete it ...
			completeElements(completedElements);
			// ... and replace the existing elements with the completed
			for(final ObjectRecord element : completedElements.values()) {
			    channel.addUpdateRequest(
			        element
			    );
			}
			SysLog.trace("completed elements", completedElements.size());
			// Void reply  
			input.setBody(null);
			Model_2.this.importing = false;
			return true;
		}

		/**
		 * Start the import
		 */
        private boolean invokeBeginImport(
			final MessageRecord input,
			final MessageRecord output
		) {
			Model_2.this.importing = true;
			output.setResourceIdentifier(newResponseId(input.getResourceIdentifier()));
			output.setBody(null);
			return true;
		}

		#if JAVA_8 #else @SuppressWarnings("rawtypes") #endif
		private boolean invokeExternalizePackage(
			final MessageRecord input,
			final MessageRecord output
		) throws ResourceException {
			try {
			    SysLog.trace("activating model");
			    final Model_1_0 model = new ModelBuilder_1(false, Model_2.this.getDelegate()).build();
			    final Path modelPackagePath = input.getResourceIdentifier().getParent().getParent();
			    final String qualifiedPackageName = modelPackagePath.getLastSegment().toClassicRepresentation();
   
			    // only test for existence if not wildcard export
			    if(
			        (!qualifiedPackageName.contains("%")) &&
			        (model.findElement(modelPackagePath) == null)
			    ) {
			    	throw ResourceExceptions.initHolder(
			    		new ResourceException(
			                "package does not exist",
							BasicException.newEmbeddedExceptionStack(
			                    ModelExceptions.MODEL_DOMAIN,
			                    ModelExceptions.PACKAGE_TO_EXTERNALIZE_DOES_NOT_EXIST,
			                    new BasicException.Parameter("package", modelPackagePath.toString())
			                )
			            )
			        );
			    }
			    SysLog.trace("Verify model constraints");
			    new ModelConstraintsChecker_2(model.getRepository()).verify();
                try(ByteArrayOutputStream bs = new ByteArrayOutputStream()){
    			    try(ZipOutputStream zip = new ZipOutputStream(bs)){
                        final List requestedFormat = (List) input.getBody().get("format");
        			    final MapperFactory_1 mapperFactory = new MapperFactory_1(requestedFormat.isEmpty() ? DEFAULT_FORMAT : requestedFormat);
        			    for(Mapper_1_0 mapper : mapperFactory) {
        			        if(
        			            Model_2.this.openmdxjdoMetadataDirectory != null && 
        			            mapper instanceof Mapper_1_1
        			        ){
        			            ((Mapper_1_1)mapper).externalize(
        			                qualifiedPackageName,
        			                model,
        			                zip,
        			                Model_2.this.openmdxjdoMetadataDirectory
        			            );
        			        }  else {
        			            mapper.externalize(
        			                qualifiedPackageName,
        			                model,
        			                zip
        			            );
        			        }
        			    }
    			    }
    			    output.setResourceIdentifier(input.getResourceIdentifier());
    			    final MappedRecord body = Records.getRecordFactory().createMappedRecord("org:omg:model1:PackageExternalizeResult");
    			    output.setBody(body);
    			    body.put("packageAsJar", bs.toByteArray());
                }
			    return true;
			} catch (ServiceException | IOException exception) {
				throw ResourceExceptions.toResourceException(exception);
			}
        }

		/**
		 * Seems to do nothing
		 */
		private boolean invokeExternalizeClassifier(
			final MessageRecord input,
			final MessageRecord output
		) {
			output.setBody(input.getBody());
			return true;
		}

		/**
		 * Get content ...
		 */
		#if JAVA_8 #else @SuppressWarnings("rawtypes") #endif
		private boolean invokeFindElementsByType(
			final MessageRecord input,
			final MessageRecord output
		) throws ResourceException {
			final List<ObjectRecord> contents = getNamespaceContent(
			    input.getResourceIdentifier().getPrefix(input.getResourceIdentifier().size()-2)
			);
			// search elements with matching types
			final String ofType = (String) input.getBody().get("ofType");
			final boolean includeSubtypes = ((Boolean)input.getBody().get("includeSubtypes"));
			final List<Path> result = new ArrayList<>();
			
			for(ObjectRecord content : contents) {
			    if(includeSubtypes) {
			        List<String> subtypes = getSubtype(ofType);
			        for(String subtype : subtypes) {
			        	if(isInstanceOf(content, subtype)){
			            	result.add(content.getResourceIdentifier());
			        	}
			        }
			    } else if(isInstanceOf(content, ofType)) {
			    	result.add(content.getResourceIdentifier());
				}
			}
			final MappedRecord outputBody = output.getBody();
			outputBody.put("ofType", ofType);
			outputBody.put("result", toIndexedRecordSet(result));
			return true;
		}

        private boolean isInstanceOf(ObjectRecord content, String subtype) {
            throw new UnsupportedOperationException("Is " + content.getValue().getRecordName() + " an instance of " + subtype);
        }

        /**
		 * Get content
		 * <p>
		 * Search elements with matching qualifiedName
		 */
		#if JAVA_8 #else @SuppressWarnings("rawtypes") #endif
		private boolean invokeResolveQualifiedName(
			final MessageRecord input,
			final MessageRecord output
		) throws ResourceException {
			final List<ObjectRecord> contents = getNamespaceContent(
			    input.getResourceIdentifier().getPrefix(input.getResourceIdentifier().size()-2)
			);  
			final Object qualifiedName = input.getBody().get("qualifiedName");
			final List<Path> result = new ArrayList<>();
			for(final ObjectRecord content : contents){
			    if(content.getValue().get("qualifiedName").equals(qualifiedName)) {
			    	result.add(content.getResourceIdentifier());
				    break;
				}
			}
			if(result.isEmpty()) {
				throw ResourceExceptions.initHolder(
					new ResourceException(
						"element not found",
						BasicException.newEmbeddedExceptionStack(
			                BasicException.Code.DEFAULT_DOMAIN,
			                BasicException.Code.NOT_FOUND, 
			                new BasicException.Parameter("params", input)
			            )
			        )
			    );
			}
			final MappedRecord outputBody = output.getBody();
			outputBody.put("qualifiedName", qualifiedName);
			outputBody.put("result", toIndexedRecordSet(result));
			return true;
		}

		/**
		 * Get content
		 * <p>
		 * Search elements with matching name
		 */
		#if JAVA_8 #else @SuppressWarnings("rawtypes") #endif
		private boolean invokeLookupElement(
			final MessageRecord input,
			final MessageRecord output
		) throws ResourceException {
			final List<ObjectRecord> contents = getNamespaceContent(
			    input.getResourceIdentifier().getPrefix(input.getResourceIdentifier().size()-2)
			);  
			final Object name = input.getBody().get("name");
			final List<Path> result = new ArrayList<>();
			for(final ObjectRecord content : contents){
				if(content.getValue().get("name").equals(name)) {
				    result.add(content.getResourceIdentifier());
				    break;
				}
			}
			if(result.isEmpty()) {
				throw ResourceExceptions.initHolder(
					new ResourceException(
						"element not found",
						BasicException.newEmbeddedExceptionStack(
			                BasicException.Code.DEFAULT_DOMAIN,
			                BasicException.Code.NOT_FOUND, 
			                new BasicException.Parameter("params", input)
			            )
			        )
			    );
			}
			final MappedRecord outputBody = output.getBody();
			outputBody.put("name", name);
			outputBody.put("result", toIndexedRecordSet(result));
			return true;
		}

    }
    
}
